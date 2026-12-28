package br.com.cleardroid.ui.history

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.ViewModel
import br.com.cleardroid.AppContainer
import br.com.cleardroid.data.local.*
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.ui.cleaning.CleanupResultActivity
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.results.ReportActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Calendar

class HistoryViewModel(private val c: AppContainer) : ViewModel() {
    val state = combine(c.history.cleanups(), c.history.scans(), c.history.actions(), stats()) { cleanups, scans, actions, stats -> State(cleanups, scans, actions, stats) }
    class State(val cleanups: List<CleanupEntity>, val scans: List<ScanEntity>, val actions: List<ActionEntity>, val stats: CleanStats)
    private fun stats() = Calendar.getInstance().run {
        val now = timeInMillis
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        c.history.stats(timeInMillis, now - 7 * Limits.DAY_MS, now - 30 * Limits.DAY_MS)
    }
    fun clear() { c.scope.launch { if (!c.cleaning.busy) { c.history.clearAll(); c.files.clear() } } }
}

class HistoryActivity : BaseActivity() {
    private val vm by model(::HistoryViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Histórico")
        observe(vm.state) { s ->
            val cleanups = s.cleanups; val scans = s.scans; val actions = s.actions
            page.redraw()
            if (cleanups.isEmpty() && scans.isEmpty() && actions.isEmpty()) { page.note("Suas análises e limpezas aparecerão aqui. O histórico fica só neste aparelho."); return@observe }
            if (cleanups.isNotEmpty()) {
                page.section("Espaço liberado")
                page.row("Hoje", s.stats.today.asSize()); page.row("Últimos 7 dias", s.stats.week.asSize()); page.row("Últimos 30 dias", s.stats.month.asSize())
                page.row("Total", "${s.stats.total.asSize()} em ${plural(s.stats.files, "arquivo", "arquivos")}")
                page.section("Limpezas")
            }
            cleanups.forEach { c ->
                page.card("${c.bytes.asSize()} liberados", "${plural(c.removed, "removido", "removidos")}, ${plural(c.failed, "falha", "falhas")}, ${plural(c.skipped, "ignorado", "ignorados")}" +
                    (if (c.categories.isEmpty()) "" else "\n${c.categories}") + if (c.finished) "" else "\nInterrompida antes do fim", c.time.asDateTime(),
                    action = Action("Ver antes e depois") { startActivity(Intent(this, CleanupResultActivity::class.java).putExtra(CleanupResultActivity.ID, c.id)) })
            }
            if (scans.isNotEmpty()) page.section("Análises")
            scans.forEach { s ->
                page.card(s.kind.label, "Condição: ${s.score} de 100", s.time.asDateTime(),
                    action = Action("Ver relatório") { startActivity(Intent(this, ReportActivity::class.java).putExtra(ReportActivity.ID, s.id)) })
            }
            if (actions.isNotEmpty()) page.section("Ações e recomendações seguidas")
            actions.forEach { page.card(it.title, it.result, it.time.asDateTime()) }
            page.card("Apagar histórico", "Remove análises, limpezas, medições de memória e a lista de arquivos encontrados. Seus arquivos não são afetados.", action = Action("Apagar histórico") {
                MaterialAlertDialogBuilder(this).setTitle("Apagar o histórico?").setMessage("Os registros do ClearDroid serão apagados e não poderão ser recuperados.")
                    .setPositiveButton("Apagar") { _, _ -> vm.clear() }.setNegativeButton("Voltar", null).present()
            })
        }
    }
}
