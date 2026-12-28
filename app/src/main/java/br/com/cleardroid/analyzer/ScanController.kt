package br.com.cleardroid.analyzer

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

sealed interface ScanState {
    data object Idle : ScanState
    data class Running(val progress: ScanProgress) : ScanState
    data class Done(val scanId: Long) : ScanState
    data object Cancelled : ScanState
    data class Failed(val message: String) : ScanState
}

/** Mantém a análise viva durante rotações de tela, sem serviço permanente. */
class ScanController(private val scope: CoroutineScope, private val analyze: AnalyzeDevice) {
    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        _state.value = ScanState.Running(ScanProgress(1, "Preparando", "", 0))
        job = scope.launch {
            _state.value = try { ScanState.Done(analyze.full { _state.value = ScanState.Running(it) }) }
            catch (e: CancellationException) { ScanState.Cancelled }
            catch (e: android.database.sqlite.SQLiteFullException) { ScanState.Failed("Falta espaço até para guardar o resultado. Apague algum arquivo e tente de novo.") }
            catch (e: Exception) { ScanState.Failed("Não foi possível concluir a análise. Nenhum arquivo foi alterado. Tente novamente.") }
        }
    }

    fun cancel() { job?.cancel() }
    fun reset() { if (job?.isActive != true) _state.value = ScanState.Idle }
}
