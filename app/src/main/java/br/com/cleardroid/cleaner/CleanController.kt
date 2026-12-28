package br.com.cleardroid.cleaner

import android.content.Context
import android.content.IntentSender
import br.com.cleardroid.analyzer.AnalyzeDevice
import br.com.cleardroid.analyzer.memory.DeviceAnalyzer
import br.com.cleardroid.data.local.*
import br.com.cleardroid.data.preferences.Notice
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.Origin
import br.com.cleardroid.work.Notifier
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.withLock

sealed interface CleanState {
    data object Idle : CleanState
    data class Running(val done: Int, val total: Int) : CleanState
    /** A tela deve abrir a confirmação do sistema e responder com [CleanController.onConsent]. */
    data class Consent(val sender: IntentSender) : CleanState
    data class Done(val cleanupId: Long) : CleanState
    data class Failed(val message: String) : CleanState
}

/** Conduz uma limpeza confirmada pelo usuário e registra o resultado real de cada item. */
class CleanController(
    private val context: Context, private val scope: CoroutineScope, private val files: FileDao, private val history: HistoryDao,
    private val device: DeviceAnalyzer, private val analyze: AnalyzeDevice, private val notifier: Notifier,
) {
    private val _state = MutableStateFlow<CleanState>(CleanState.Idle)
    val state: StateFlow<CleanState> = _state
    private var consent: CompletableDeferred<Boolean>? = null
    private var consentLaunched = false
    val busy get() = _state.value is CleanState.Running || _state.value is CleanState.Consent

    /** Evita abrir duas vezes a mesma janela quando a tela é recriada. */
    fun takeConsent(): Boolean = !consentLaunched.also { consentLaunched = true }
    fun onConsent(ok: Boolean) { consent?.complete(ok) }
    fun reset() { if (!busy) _state.value = CleanState.Idle }

    fun start(total: Int) {
        if (busy) return
        _state.value = CleanState.Running(0, total)
        scope.launch {
            try { _state.value = CleanState.Done(analyze.indexLock.withLock { run(total) }) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { _state.value = CleanState.Failed("A limpeza foi interrompida. Abra o histórico para ver o que já tinha sido concluído.") }
        }
    }

    private suspend fun run(total: Int): Long {
        val before = device.read()
        val oldRecs = history.latestOnce()?.let { ReportCodec.decode(it.json).recommendations }.orEmpty()
        var record = CleanupEntity(time = System.currentTimeMillis(), freeBefore = before.storageFree, ramBefore = before.ramAvailable)
        val id = history.addCleanup(record)
        record = record.copy(id = id)
        val gateway = AndroidDeletionGateway(context) { sender ->
            val answer = CompletableDeferred<Boolean>().also { consent = it }
            consentLaunched = false
            _state.value = CleanState.Consent(sender)
            answer.await().also { _state.value = CleanState.Running(record.removed + record.failed + record.skipped, total) }
        }
        val kinds = sortedMapOf<Category, Int>()
        val origins = sortedMapOf<Origin, Long>()
        val engine = CleaningEngine(gateway, files::kept)
        var last = 0L
        while (true) {
            val page = files.selectedAfter(last, 500)
            if (page.isEmpty()) break
            last = page.last().id
            engine.clean(page) { r ->
                history.addItems(listOf(CleanupItemEntity(cleanupId = id, name = r.item.name, size = r.item.size, status = r.status, reason = r.reason)))
                record = when (r.status) {
                    ItemStatus.REMOVED -> {
                        kinds[r.item.category] = (kinds[r.item.category] ?: 0) + 1
                        Origin.of(r.item).let { origins[it] = (origins[it] ?: 0) + r.item.size }
                        val main = origins.maxBy { it.value }
                        files.remove(listOf(r.item.id))
                        record.copy(removed = record.removed + 1, bytes = record.bytes + r.item.size, categories = kinds.entries.joinToString { "${it.key.label}: ${it.value}" },
                            origin = main.key.name, originBytes = main.value)
                    }
                    ItemStatus.FAILED -> record.copy(failed = record.failed + 1)
                    ItemStatus.SKIPPED -> record.copy(skipped = record.skipped + 1)
                }
                history.updateCleanup(record)
                _state.value = CleanState.Running(record.removed + record.failed + record.skipped, total)
            }
        }
        files.clearSelection()
        history.pruneItems(System.currentTimeMillis() - 30 * Limits.DAY_MS)
        val report = analyze.afterCleaning()
        val pending = report.recommendations.map { it.id }.toSet()
        history.updateCleanup(record.copy(finished = true, freeAfter = report.device.storageFree, ramAfter = report.device.ramAvailable,
            resolved = oldRecs.filter { it.id !in pending }.joinToString("\n") { it.problem },
            pending = report.recommendations.joinToString("\n") { it.problem }))
        notifier.show(Notice.OPERATION, "Limpeza concluída", "${plural(record.removed, "item removido", "itens removidos")}, ${record.bytes.asSize()} liberados." +
            if (record.failed > 0) " ${plural(record.failed, "item falhou", "itens falharam")}." else "")
        return id
    }
}
