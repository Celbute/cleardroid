package br.com.cleardroid.work

import android.content.Context
import androidx.work.*
import br.com.cleardroid.App
import br.com.cleardroid.AppContainer
import br.com.cleardroid.data.preferences.Notice
import br.com.cleardroid.data.preferences.Schedule
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.CauseEngine
import br.com.cleardroid.domain.usecase.RamAlert
import br.com.cleardroid.domain.usecase.RamRules
import br.com.cleardroid.domain.usecase.RiskEngine
import br.com.cleardroid.ui.ram.RamOptimizeActivity
import br.com.cleardroid.ui.cleaning.ConfirmActivity
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/** Análise periódica leve e somente leitura. Nunca exclui arquivos. */
class ScheduledScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as App).container
        c.ownCache.expire(System.currentTimeMillis())
        if (c.preferences.settings.first().prepare && c.scanner.hasAnySource() && !c.analyze.indexLock.isLocked) return prepare(c)
        val report = c.analyze.light()
        val last = c.history.latestOnce()?.time ?: 0
        if (System.currentTimeMillis() - last > 14 * Limits.DAY_MS) c.notifier.show(Notice.RESCAN, "Nova análise recomendada", if (last == 0L) "Você ainda não fez uma análise completa." else "A última análise completa foi em ${last.asDate()}.", gap = 7 * Limits.DAY_MS)
        c.notifier.show(Notice.SCHEDULED, "Análise agendada concluída", "${report.device.storageFree.asSize()} livres. Nenhum arquivo foi alterado.")
        report.causes.firstOrNull { it.id == "storage" }?.let { c.notifier.show(Notice.STORAGE, it.title, it.evidence) }
        report.recommendations.firstOrNull { it.level != Level.INFO && it.id != "storage" }?.let { c.notifier.show(Notice.RECOMMENDATION, it.problem, it.explanation) }
        return Result.success()
    }

    /** Deixa a sugestão pronta e avisa. A exclusão só acontece se o usuário abrir a lista e autorizar. */
    private suspend fun prepare(c: AppContainer): Result {
        c.analyze.full(ScanKind.PREPARED) {}
        val found = RiskEngine.safest(c.files.candidates(), System.currentTimeMillis())
        if (found.isNotEmpty()) c.notifier.show(Notice.RECOMMENDATION, "Limpeza pronta para sua autorização",
            "${plural(found.size, "item sugerido", "itens sugeridos")}, cerca de ${found.sumOf { it.size }.asSize()}. Nada foi excluído. Abra para revisar.", ConfirmActivity.smart(applicationContext))
        else c.notifier.show(Notice.SCHEDULED, "Análise agendada concluída", "Nada para limpar por enquanto.")
        val large = c.files.large(Limits.LARGE_FILE); val old = c.files.downloads(System.currentTimeMillis() - c.preferences.settings.first().oldDays * Limits.DAY_MS)
        if (large.count >= 10 || old.count >= 20) c.notifier.show(Notice.REVIEW, "Arquivos que você pode revisar",
            "${plural(large.count, "arquivo grande", "arquivos grandes")} (${large.bytes.asSize()}) e ${plural(old.count, "download antigo", "downloads antigos")} (${old.bytes.asSize()}). Não significa que sejam lixo.", gap = 7 * Limits.DAY_MS)
        val d = c.device.read()
        CauseEngine.analyze(d, null, null, c.preferences.settings.first().limits).firstOrNull { it.id == "storage" }?.let { c.notifier.show(Notice.STORAGE, it.title, it.evidence) }
        return Result.success()
    }
}

/** Mede a RAM de tempos em tempos, só quando o usuário ativa. Não encerra nada. */
class RamCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as App).container
        val r = c.ram.read()
        c.ram.record(r, 60_000)
        val limit = c.preferences.settings.first().ramLimit
        val alert = RamRules.alert(r, c.history.ramSince(r.time - Limits.DAY_MS), limit) ?: return Result.success()
        c.notifier.show(Notice.MEMORY, if (alert == RamAlert.RECURRING) "Pouca memória com frequência" else "Pouca memória disponível",
            "${r.available.asSize()} disponíveis de ${r.total.asSize()}. Abra para ver as recomendações.", RamOptimizeActivity.analyze(applicationContext), gap = 12 * 3_600_000L)
        return Result.success()
    }
}

object Scheduler {
    fun ram(context: Context, minutes: Int) {
        val manager = WorkManager.getInstance(context)
        if (minutes == 0) { manager.cancelUniqueWork("ram_check"); return }
        manager.enqueueUniquePeriodicWork("ram_check", ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            PeriodicWorkRequestBuilder<RamCheckWorker>(minutes.toLong(), TimeUnit.MINUTES).setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
    }

    private const val NAME = "scheduled_scan"
    fun apply(context: Context, schedule: Schedule) {
        val manager = WorkManager.getInstance(context)
        if (schedule == Schedule.OFF) { manager.cancelUniqueWork(NAME); return }
        manager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
            PeriodicWorkRequestBuilder<ScheduledScanWorker>(schedule.days, TimeUnit.DAYS).setInitialDelay(schedule.days, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build())
    }
}
