package br.com.cleardroid.analyzer

import android.content.Context
import android.net.Uri
import br.com.cleardroid.analyzer.apps.AppAnalyzer
import br.com.cleardroid.analyzer.files.DuplicateFinder
import br.com.cleardroid.analyzer.files.FileScanner
import br.com.cleardroid.analyzer.memory.DeviceAnalyzer
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.data.TuningSource
import br.com.cleardroid.data.local.*
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.*
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.permissions.PermissionManager
import br.com.cleardroid.data.preferences.Preferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ScanProgress(val step: Int, val title: String, val detail: String, val percent: Int)

/** Diagnóstico somente leitura. Não conhece nem depende da camada de limpeza. */
class AnalyzeDevice(
    private val context: Context, private val device: DeviceAnalyzer, private val scanner: FileScanner,
    private val apps: AppAnalyzer, private val permissions: PermissionManager, private val files: FileDao, private val history: HistoryDao, private val preferences: Preferences, private val tuning: TuningSource,
) {
    /** Impede que duas análises, ou uma análise e uma limpeza, mexam no índice ao mesmo tempo. */
    val indexLock = Mutex()

    suspend fun full(kind: ScanKind = ScanKind.FULL, onProgress: (ScanProgress) -> Unit): Long = indexLock.withLock { scanAll(kind, onProgress) }

    private suspend fun scanAll(kind: ScanKind, onProgress: (ScanProgress) -> Unit): Long {
        try {
            onProgress(ScanProgress(1, "Aparelho e memória", "Lendo modelo, espaço livre e memória disponível.", 5))
            files.discardStaged()
            val tune = tuning.get()
            val cpu = device.cpu() // antes da varredura, para não medir o esforço do próprio ClearDroid
            onProgress(ScanProgress(2, "Arquivos", "Procurando arquivos nas áreas que você autorizou.", 15))
            var outcome: FileScanner.Outcome? = null
            if (scanner.hasAnySource()) {
                outcome = scanner.scan { onProgress(ScanProgress(2, "Arquivos", "${plural(it, "arquivo encontrado", "arquivos encontrados")} até agora.", 30)) }
                val finder = DuplicateFinder { context.contentResolver.openInputStream(Uri.parse(it.uri)) }
                val sizes = files.repeatedSizes(tune.minDuplicate, tune.maxDuplicate)
                sizes.forEachIndexed { i, size ->
                    onProgress(ScanProgress(3, "Duplicados", "Comparando o conteúdo de arquivos com o mesmo tamanho (${i + 1} de ${sizes.size}).", 40 + 40 * i / sizes.size))
                    val groups = finder.group(files.stagedWithSize(size))
                    groups.forEach { (hash, items) -> items.map { it.id }.chunked(500).forEach { files.setGroup(it, hash) } }
                }
            }
            onProgress(ScanProgress(4, "Aplicativos", "Consultando os aplicativos que o Android permite listar.", 82))
            val appSummary = apps.summarize(apps.list())
            onProgress(ScanProgress(5, "Recomendações", "Organizando os resultados.", 95))
            files.commitStaged()
            val summary = if (outcome != null) fileSummary() else null
            if (outcome != null) rememberFolders()
            return history.addScan(build(kind, summary, appSummary, checks(outcome, appSummary, cpu), cpu).entity())
        } catch (e: Throwable) {
            withContext(NonCancellable) { files.discardStaged() } // cancelada: mantém a lista anterior
            throw e
        }
    }

    /** Leve: não percorre arquivos. Usada no agendamento. */
    suspend fun light(): Report {
        val appSummary = apps.summarize(apps.list())
        val report = build(ScanKind.SCHEDULED, null, appSummary, checks(null, appSummary)
            .map { if (it.name == FILES || it.name == DUPLICATES) it.copy(note = "Não faz parte da análise agendada, que é leve.") else it })
            .let { r -> r.copy(recommendations = r.recommendations.filter { it.id != "permission" }) }
        history.addScan(report.entity())
        return report
    }

    /** Reavalia as condições após uma limpeza, a partir do índice já atualizado. */
    suspend fun afterCleaning(): Report {
        files.dissolveSingles()
        val appSummary = apps.summarize(apps.list())
        val report = build(ScanKind.AFTER_CLEANING, fileSummary(), appSummary, checks(FileScanner.Outcome(0, 0), appSummary))
        history.addScan(report.entity())
        return report
    }

    private suspend fun rememberFolders() {
        val now = System.currentTimeMillis()
        history.addFolders(files.folders(200).map { FolderSizeEntity(now, it.location, it.bytes) })
        history.pruneFolders(now - 60 * Limits.DAY_MS)
    }

    /** Pastas que cresceram em relação à análise mais antiga dos últimos 30 dias (com ao menos um dia de diferença). */
    suspend fun growth(): Pair<Long, List<Pair<FolderTotal, Long>>>? {
        val now = System.currentTimeMillis()
        val time = history.folderBaseline(now - 30 * Limits.DAY_MS, now - Limits.DAY_MS) ?: return null
        return (now - time) / Limits.DAY_MS to GrowthDetector.detect(history.foldersAt(time).associate { it.location to it.bytes }, files.folders(200))
    }

    private suspend fun build(kind: ScanKind, f: FileSummary?, a: AppSummary, checks: List<Check>, cpu: Cpu? = null): Report {
        val d = device.read().copy(cpu = cpu)
        val causes = CauseEngine.analyze(d, f, a, preferences.settings.first().limits)
        return Report(System.currentTimeMillis(), kind, d, f, a, checks, causes, RecommendationEngine.build(d, f, a, causes), ScoreCalculator.calculate(d, f, a))
    }

    private fun Report.entity() = ScanEntity(time = time, kind = kind, score = score.total, json = ReportCodec.encode(this))

    private suspend fun fileSummary(): FileSummary {
        val cats = files.categories()
        fun cat(c: Category) = cats.firstOrNull { it.category == c }
        val large = files.large(Limits.LARGE_FILE)
        val downloads = files.downloads(Long.MAX_VALUE)
        val oldDays = preferences.settings.first().oldDays
        val old = files.downloads(System.currentTimeMillis() - oldDays * Limits.DAY_MS)
        val growing = growth()?.let { (days, list) -> list.take(3).map { (f, more) -> "${f.location} (+${more.asSize()} em ${plural(days.toInt(), "dia", "dias")})" } }.orEmpty()
        return FileSummary(cats, large.count, large.bytes, files.dupGroups(), files.dupWaste(),
            cat(Category.APK)?.count ?: 0, cat(Category.APK)?.bytes ?: 0, cat(Category.TEMP)?.count ?: 0, cat(Category.TEMP)?.bytes ?: 0,
            downloads.count, downloads.bytes, old.count, old.bytes, oldDays, growing)
    }

    private suspend fun checks(outcome: FileScanner.Outcome?, a: AppSummary, cpu: Cpu? = null): List<Check> {
        val access = permissions.fileAccess()
        val fileCheck = when {
            outcome == null -> CheckStatus.LIMITED to "Sem permissão nem pasta escolhida."
            Compat.systemDelete -> CheckStatus.LIMITED to buildString {
                append(when (access) {
                    Access.FULL -> "Fotos, vídeos e áudios verificados."
                    Access.PARTIAL -> "Só as mídias que você liberou foram verificadas."
                    Access.NONE -> "Só as pastas e arquivos que você escolheu foram verificados."
                })
                append(" No Android ${android.os.Build.VERSION.RELEASE}, documentos, APKs e compactados só aparecem se você escolher a pasta ou os arquivos.")
            }
            access == Access.FULL -> CheckStatus.DONE to "Arquivos do armazenamento compartilhado verificados."
            else -> CheckStatus.LIMITED to "Só as pastas e arquivos que você escolheu foram verificados."
        }
        val tune = tuning.get()
        val unread = outcome?.unreadable?.takeIf { it > 0 }?.let { " ${plural(it, "local não pôde ser lido", "locais não puderam ser lidos")}." }.orEmpty()
        return listOf(
            Check("Armazenamento interno", CheckStatus.DONE, "Espaço total e livre medidos."),
            Check("Memória RAM", CheckStatus.DONE, "Medição do momento; varia o tempo todo."),
            Check(FILES, fileCheck.first, fileCheck.second + unread),
            Check(DUPLICATES, fileCheck.first, if (outcome == null) "Depende do acesso aos arquivos." else "Conteúdo comparado em arquivos ${if (tune.maxDuplicate == Long.MAX_VALUE) "a partir de ${tune.minDuplicate.asSize()}" else "de ${tune.minDuplicate.asSize()} a ${tune.maxDuplicate.asSize()}"}, dentro das áreas acessíveis."),
            Check("Aplicativos", if (a.usageAccess && Compat.appStorageStats) CheckStatus.DONE else CheckStatus.LIMITED, when {
                !a.usageAccess -> "${a.total} listados. Tamanho completo e uso dependem do acesso aos dados de uso, que é opcional."
                !Compat.appStorageStats -> "${a.total} listados. Antes do Android 8, só o tamanho do instalador está disponível."
                else -> "${a.total} listados com tamanho e uso."
            }),
            if (device.hasBattery()) Check("Temperatura", CheckStatus.DONE, "Lida da bateria" + if (android.os.Build.VERSION.SDK_INT >= 29) " e do aviso térmico do Android." else ".")
            else if (android.os.Build.VERSION.SDK_INT >= 29) Check("Temperatura", CheckStatus.LIMITED, "Só o aviso térmico do Android. Este aparelho não tem bateria para medir.")
            else Check("Temperatura", CheckStatus.UNSUPPORTED, "Este aparelho não tem bateria para medir, e o Android não informa outra temperatura."),
            if (cpu != null) Check("Processador", CheckStatus.LIMITED, "Média de ${cpu.average}% e pico de ${cpu.peak}% em cerca de 5 segundos. O uso por aplicativo não é informado.")
            else Check("Processador", CheckStatus.UNSUPPORTED, "A partir do Android 8, o sistema não mostra o uso do processador a aplicativos comuns."),
            if (a.usageAccess && Compat.appStorageStats) Check("Cache dos aplicativos", CheckStatus.LIMITED, "${a.cacheBytes.asSize()} no total. Só você pode limpar, nas configurações de cada aplicativo.")
            else Check("Cache dos aplicativos", CheckStatus.UNSUPPORTED, "Medir exige Android 8 ou mais novo e o acesso aos dados de uso."),
            if (device.hasBattery()) Check("Bateria por aplicativo e inicialização", CheckStatus.UNSUPPORTED, "O Android só mostra o consumo por aplicativo na própria tela de bateria e não informa o peso na inicialização.")
            else Check("Inicialização", CheckStatus.UNSUPPORTED, "O Android não informa o peso de cada aplicativo na inicialização."),
        )
    }

    private companion object { const val FILES = "Arquivos"; const val DUPLICATES = "Duplicados" }
}
