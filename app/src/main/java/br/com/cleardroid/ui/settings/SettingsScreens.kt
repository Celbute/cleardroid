package br.com.cleardroid.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings as AndroidSettings
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.data.preferences.*
import br.com.cleardroid.databinding.ViewSwitchBinding
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.ui.apps.askUsageAccess
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.scan.ScanActivity
import br.com.cleardroid.work.Scheduler
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.preferences.settings
    fun notice(n: Notice, on: Boolean) { viewModelScope.launch { c.preferences.setNotice(n, on) } }
    fun tips(on: Boolean) { viewModelScope.launch { c.preferences.setTips(on) } }
    fun prepare(on: Boolean) { viewModelScope.launch { c.preferences.setPrepare(on) } }
    fun limits(l: StorageLimits, then: () -> Unit) { viewModelScope.launch { c.preferences.setLimits(l); then() } }
    fun oldDays(d: Int, then: () -> Unit) { viewModelScope.launch { c.preferences.setOldDays(d); then() } }
    fun performance(m: Performance, then: () -> Unit) { viewModelScope.launch { c.preferences.setPerformance(m); then() } }
    fun ramLimit(pct: Int, then: () -> Unit) { viewModelScope.launch { c.preferences.setRamLimit(pct); then() } }
    suspend fun ramMinutes(minutes: Int) = c.preferences.setRamMinutes(minutes)
    suspend fun schedule(s: Schedule) = c.preferences.setSchedule(s)
}

class SettingsActivity : BaseActivity() {
    private val vm by model(::SettingsViewModel)
    private lateinit var page: LinearLayout

    private val askFiles = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.none { it }) toast("Permissão não concedida. Para mudar depois, use Permissões do Android.")
    }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val pickFolder = registerForActivityResult(PickFolder()) { it?.let { uri -> keep(listOf(uri)) } }
    private val pickFiles = registerForActivityResult(object : ActivityResultContracts.OpenMultipleDocuments() {
        override fun createIntent(context: android.content.Context, input: Array<String>) = super.createIntent(context, input)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true).addFlags(GRANT or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    }) { keep(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = scrollScreen("Configurações")
    }

    override fun onResume() { super.onResume(); render() }

    private fun render() { lifecycleScope.launch { draw() } }

    private suspend fun draw() {
        val s = vm.settings.first()
        val cache = withContext(Dispatchers.IO) { container.ownCache.size() }
        val p = container.permissions
        page.redraw()

        page.section("Aparência")
        val theme = container.theme
        page.card(theme.mode.label, "Tema das telas do ClearDroid.", action = Action("Mudar tema") {
            MaterialAlertDialogBuilder(this@SettingsActivity).setTitle("Tema").setSingleChoiceItems(ThemeMode.entries.map { it.label }.toTypedArray(), theme.mode.ordinal) { d, i ->
                d.dismiss(); theme.mode = ThemeMode.entries[i]; render()
            }.present()
        })

        page.section("Permissões")
        page.card("Fotos, vídeos e áudios" + if (Compat.classicFiles) " e outros arquivos" else "",
            "Usado para encontrar arquivos grandes e duplicados e, com a sua confirmação, excluí-los.",
            when (p.fileAccess()) { Access.FULL -> "✓ Permitido"; Access.PARTIAL -> "▲ Permitido em parte"; Access.NONE -> "— Não permitido" },
            action = if (p.fileAccess() == Access.FULL) null else Action("Permitir") { askFiles.launch(p.filePermissions()) })
        page.card("Dados de uso (opcional)", "Mostra o tamanho completo dos aplicativos e quando foram usados.", if (p.usageAccess()) "✓ Permitido" else "— Não permitido",
            action = if (p.usageAccess()) null else Action("Permitir") { askUsageAccess() })
        page.card("Notificações (opcional)", "Avisa sobre análises agendadas, pouco espaço e resultados.", if (p.notifications()) "✓ Permitidas" else "— Não permitidas",
            action = if (p.notifications()) null else Action("Permitir") { requestNotifications() })
        page.card("Mudar permissões", "Você pode retirar qualquer permissão quando quiser. O restante do aplicativo continua funcionando.", action = Action("Permissões do Android") { appDetails(packageName) })

        val folders = hasFolderPicker; val files = hasFilePicker
        page.section("Pastas e arquivos extras")
        if (!folders && !files) page.note("Este aparelho não oferece a tela do Android para escolher pastas e arquivos, o que é comum em TVs. " + if (Compat.classicFiles) "A análise usa a permissão de arquivos." else "Por isso, documentos e APKs não entram na análise. Fotos, vídeos e áudios entram normalmente.")
        else page.note(if (Compat.systemDelete) "Neste Android, documentos, APKs e compactados só são analisados se você os escolher. O Android não deixa liberar a pasta Downloads inteira: escolha uma subpasta dela ou os arquivos desejados."
            else "Escolha uma pasta para incluir na análise, como a do cartão de memória.")
        if (folders || files) page.card("Incluir na análise", "Inclusões valem até você removê-las.", action = if (!folders) null else Action("Adicionar pasta") { launch { pickFolder.launch(null) } }, second = if (!files) null else Action("Adicionar arquivos") { launch { pickFiles.launch(arrayOf("*/*")) } })
        val sources = container.scanner.userSources()
        sources.filter { it.pathSegments.firstOrNull() == "tree" }.forEach { uri ->
            page.card(DocumentsContract.getTreeDocumentId(uri).substringAfter(':').ifEmpty { "Volume inteiro" }, "", "Pasta incluída", action = Action("Remover da análise") { release(listOf(uri)) })
        }
        sources.filter { it.pathSegments.firstOrNull() != "tree" }.takeIf { it.isNotEmpty() }?.let { list ->
            page.card(plural(list.size, "arquivo incluído", "arquivos incluídos"), "Remover da análise não exclui os arquivos.", action = Action("Remover da análise") { release(list) })
        }

        page.section("Critérios da análise")
        val limits = listOf(StorageLimits(70, 85), StorageLimits(), StorageLimits(80, 95))
        page.card("Atenção em ${s.limits.attention}%, crítico em ${s.limits.critical}%", "Ocupação do armazenamento a partir da qual o ClearDroid avisa. São limites de referência, não prova de lentidão.", action = Action("Mudar limites") {
            pick("Limites de ocupação", limits.map { "Atenção em ${it.attention}%, crítico em ${it.critical}%" }, limits.indexOf(s.limits)) { vm.limits(limits[it], ::render) }
        })
        val periods = listOf(30, 90, 180, 365)
        page.card("Arquivos antigos: ${s.oldDays} dias", "Tempo sem modificação. A idade sozinha nunca torna um arquivo dispensável.", action = Action("Mudar período") {
            pick("Sem modificação há mais de", periods.map { "$it dias" }, periods.indexOf(s.oldDays)) { vm.oldDays(periods[it], ::render) }
        })

        page.section("Desempenho")
        page.card(s.performance.label, s.performance.note, action = Action("Mudar modo") {
            pick("Modo de desempenho", Performance.entries.map { "${it.label}: ${it.note}" }, s.performance.ordinal) { vm.performance(Performance.entries[it], ::render) }
        })

        page.section("Alertas de memória")
        val waits = listOf(0 to "Desativada", 30 to "A cada 30 minutos", 60 to "A cada hora", 180 to "A cada 3 horas", 360 to "A cada 6 horas")
        page.card("Verificação: ${waits.firstOrNull { it.first == s.ramMinutes }?.second?.lowercase() ?: "personalizada"}", "Mede a RAM de tempos em tempos e avisa se houver pouca, no máximo uma vez a cada 12 horas. Também alimenta o histórico. Não encerra nada.", action = Action("Mudar verificação") {
            pick("Verificar a memória", waits.map { it.second }, waits.indexOfFirst { it.first == s.ramMinutes }) { i -> lifecycleScope.launch {
                vm.ramMinutes(waits[i].first); Scheduler.ram(applicationContext, waits[i].first); render()
                if (i > 0 && !p.notifications()) requestNotifications()
            } }
        })
        val floors = listOf(10, 15, 20, 25)
        page.card("Avisar abaixo de ${s.ramLimit}% disponível", "O aviso do próprio Android sobre memória baixa vale sempre. O consumo por aplicativo não é informado pelo Android, então não há alerta para isso.", action = Action("Mudar limite") {
            pick("Limite de memória disponível", floors.map { "$it%" }, floors.indexOf(s.ramLimit)) { vm.ramLimit(floors[it], ::render) }
        })

        page.section("Análise agendada")
        page.card(s.schedule.label, "Verifica o aparelho e avisa você. Nunca exclui arquivos. O horário exato é definido pelo Android para poupar bateria.", action = Action("Mudar frequência") {
            MaterialAlertDialogBuilder(this@SettingsActivity).setTitle("Frequência").setSingleChoiceItems(Schedule.entries.map { it.label }.toTypedArray(), s.schedule.ordinal) { d, i ->
                d.dismiss()
                lifecycleScope.launch {
                    val chosen = Schedule.entries[i]
                    vm.schedule(chosen); Scheduler.apply(applicationContext, chosen); render()
                    if (chosen != Schedule.OFF && !p.notifications()) requestNotifications()
                }
            }.present()
        })

        ViewSwitchBinding.inflate(layoutInflater, page, true).root.apply { text = "Deixar a limpeza pronta para eu autorizar"; isChecked = s.prepare; isSaveEnabled = false; setOnCheckedChangeListener { _, on -> vm.prepare(on) } }

        page.section("Avisos")
        Notice.entries.forEach { n ->
            ViewSwitchBinding.inflate(layoutInflater, page, true).root.apply { text = n.label; isChecked = n in s.notices; isSaveEnabled = false; setOnCheckedChangeListener { _, on -> vm.notice(n, on) } }
        }

        page.section("Dicas")
        page.note("Depois de uma melhoria, uma linha explica o que mudou e como evitar que o problema volte.")
        ViewSwitchBinding.inflate(layoutInflater, page, true).root.apply { text = "Mostrar dicas nos resultados"; isChecked = s.tips; isSaveEnabled = false; setOnCheckedChangeListener { _, on -> vm.tips(on) } }

        page.section("Cache do ClearDroid")
        page.card(cache.asSize(), "São arquivos temporários deste aplicativo. Suas configurações e o histórico não são afetados.", action = Action("Limpar cache do ClearDroid") {
            lifecycleScope.launch {
                val freed = withContext(Dispatchers.IO) { container.ownCache.clear() }
                toast(if (freed > 0) "${freed.asSize()} liberados." else "Não havia nada para liberar."); render()
            }
        })

        page.section("Privacidade")
        page.card("Seus dados ficam no aparelho", "O ClearDroid não tem acesso à internet, não exige conta e não mostra anúncios.", action = Action("Ler política de privacidade") { startActivity(Intent(this@SettingsActivity, PrivacyActivity::class.java)) })
        page.note("ClearDroid ${packageManager.getPackageInfo(packageName, 0).versionName}")
    }

    private fun requestNotifications() {
        val permission = "android.permission.POST_NOTIFICATIONS"
        if (Compat.granularMedia && checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(permission)) askNotifications.launch(permission)
        else if (android.os.Build.VERSION.SDK_INT >= 26 && !isTv) open(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName))
        else appDetails(packageName)
    }

    private fun launch(run: () -> Unit) = try { run() } catch (e: android.content.ActivityNotFoundException) { toast("Este aparelho não oferece o seletor de arquivos do Android.") }

    private fun keep(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (holdAccess(uris) == 0) { toast("O Android não permitiu guardar esse acesso."); return }
        MaterialAlertDialogBuilder(this).setTitle("Incluído na análise").setMessage("Quer analisar agora com os novos itens?")
            .setPositiveButton("Analisar agora") { _, _ -> startActivity(Intent(this, ScanActivity::class.java)) }.setNegativeButton("Depois", null).present()
    }

    private fun release(uris: List<Uri>) {
        uris.forEach { uri ->
            val held = contentResolver.persistedUriPermissions.firstOrNull { it.uri == uri } ?: return@forEach
            runCatching { contentResolver.releasePersistableUriPermission(uri, if (held.isWritePermission) GRANT else Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        render()
    }

    private fun pick(title: String, options: List<String>, current: Int, done: (Int) -> Unit) {
        MaterialAlertDialogBuilder(this).setTitle(title).setSingleChoiceItems(options.toTypedArray(), current) { d, i -> d.dismiss(); done(i) }.present()
    }
}

class DeviceViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun read() = withContext(Dispatchers.IO) { c.device.read() }
}

/** RF01 e RF09: identificação do aparelho e explicação da memória. */
class DeviceActivity : BaseActivity() {
    private val vm by model(::DeviceViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Informações do aparelho")
        fun render() { lifecycleScope.launch {
            val d = vm.read()
            page.redraw()
            page.section("Memória RAM")
            page.row("Total", d.ramTotal.asSize())
            page.row("Em uso", (d.ramTotal - d.ramAvailable).asSize())
            page.row("Disponível agora", "${d.ramAvailable.asSize()} (${d.ramAvailablePct.asPct()})")
            page.row("Pressão de memória", if (d.lowMemory) "▲ O Android sinaliza memória baixa" else "✓ Normal")
            page.card("O que isso significa", "A RAM guarda o que está em uso agora, e este número muda a cada instante. O Android já cuida dela sozinho: memória ocupada é normal e ajuda os aplicativos a abrirem mais rápido.\n\nFechar tudo à força costuma piorar, porque os aplicativos precisam recomeçar do zero.", action = Action("Medir de novo") { render() })
            val battery = container.device.hasBattery()
            if (battery || d.thermal != null) page.section("Temperatura")
            if (battery) page.row("Bateria", d.batteryTemp?.let { "${it.toInt()} °C" } ?: "Não informada")
            d.thermal?.let { page.row("Restrição térmica", if (it >= 2) "▲ O Android está limitando o aparelho" else "✓ Nenhuma relevante") }
            if (battery) page.card("Bateria por aplicativo", "O Android só mostra esse consumo na própria tela.", action = Action("Abrir uso da bateria") { open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) })
            page.section("Aparelho")
            page.row("Fabricante", d.manufacturer); page.row("Modelo", d.model)
            page.row("Android", "${d.release} (API ${d.api})"); page.row("Processador", d.abi)
            page.row("Ligado há", plural(d.uptimeDays, "dia", "dias"))
            page.section("Armazenamento")
            page.row("Total", d.storageTotal.asSize()); page.row("Usado", d.storageUsed.asSize()); page.row("Livre", d.storageFree.asSize())
            if (d.removable.isEmpty()) page.row(if (isTv) "Pendrive ou cartão" else "Cartão de memória", "Não detectado")
            d.removable.forEach { page.row(if (isTv) "Pendrive ou cartão" else "Cartão de memória", it) }
            page.section("O que funciona neste Android")
            page.row("Análise de documentos e APKs", if (Compat.classicFiles) "✓ Com permissão de arquivos" else if (!hasFolderPicker) "Não oferecida neste aparelho" else "Só nas pastas e arquivos escolhidos")
            page.row("Exclusão de mídia", if (Compat.systemDelete) "✓ Com confirmação do Android" else "✓ Com confirmação no ClearDroid")
            page.row("Tamanho completo dos aplicativos", if (Compat.appStorageStats) "✓ Com acesso aos dados de uso" else "Não oferecido pelo Android")
        } }
        render()
    }
}

class PrivacyActivity : BaseActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Política de privacidade")
        page.card("O que é analisado", "Modelo do aparelho, espaço, memória, lista de aplicativos e, com a sua permissão, nome, tamanho, data, local e conteúdo dos arquivos. O conteúdo só é lido para comparar possíveis duplicados.")
        page.card("Onde fica", "Tudo é processado e guardado neste aparelho. O ClearDroid não tem permissão de internet, então não consegue enviar seus dados. Não há conta, anúncios nem rastreamento.")
        page.card("O que fica guardado", "O resultado das análises, os nomes dos arquivos encontrados e o histórico de limpezas e o tamanho das pastas em cada análise e medições da memória por 30 dias. Os nomes dos arquivos excluídos são apagados do histórico depois de 30 dias. Você pode apagar tudo em Histórico › Apagar histórico. Desinstalar o aplicativo também apaga.")
        page.card("O que é removido", "Somente os arquivos que você selecionar e confirmar. Análises, inclusive as agendadas, nunca excluem nada. Backups de conversas e dados de outros aplicativos não são listados nem removidos.")
        page.card("O que não pode ser analisado", "Dados internos de outros aplicativos, arquivos do sistema e o uso de processador por aplicativo. No Android 11 ou mais novo, documentos e APKs só aparecem se você os escolher; em TVs sem seletor de arquivos, não aparecem.")
        page.card("O que depende do Android", "Limpar o cache de outros aplicativos, forçar a parada deles, desinstalar, reiniciar e mudar configurações são ações feitas por você nas telas do Android.")
        page.card("Estimado ou medido", "“Talvez recuperável” é uma estimativa. “Liberado” só conta arquivos cuja exclusão foi confirmada. O ClearDroid não mede velocidade.")
    }
}
