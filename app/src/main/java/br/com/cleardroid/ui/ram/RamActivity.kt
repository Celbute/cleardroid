package br.com.cleardroid.ui.ram

import android.content.Intent
import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.R
import br.com.cleardroid.databinding.ViewRamBinding
import br.com.cleardroid.databinding.ViewRamHistoryBinding
import br.com.cleardroid.databinding.ViewSwitchBinding
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.Ram
import br.com.cleardroid.domain.usecase.RamRules
import br.com.cleardroid.ui.apps.AppsActivity
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.settings.SettingsActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.abs

enum class Range(val ms: Long) { LIVE(0), DAY(Limits.DAY_MS), WEEK(7 * Limits.DAY_MS), MONTH(30 * Limits.DAY_MS) }

class RamViewModel(private val c: AppContainer) : ViewModel() {
    class State(val ram: Ram, val previous: Ram?, val own: Long?, val limit: Int, val range: Range, val points: List<RamSample>)
    val state = MutableStateFlow<State?>(null)
    var range = Range.DAY
    var auto = false
    private val live = ArrayDeque<RamSample>()

    fun refresh() = viewModelScope.launch(Dispatchers.IO) {
        val r = c.ram.read()
        c.ram.record(r, 60_000)
        synchronized(live) { live += RamSample(r.time, r.total, r.available, r.low); if (live.size > 120) live.removeFirst() }
        publish(r, state.value?.ram, c.ram.own())
    }
    fun pick(r: Range) { range = r; viewModelScope.launch(Dispatchers.IO) { state.value?.let { publish(it.ram, it.previous, it.own) } } }
    private suspend fun publish(r: Ram, previous: Ram?, own: Long?) {
        val shown = range
        val points = if (shown == Range.LIVE) synchronized(live) { live.toList() } else c.history.ramSince(r.time - shown.ms)
        state.value = State(r, previous, own, c.preferences.settings.first().ramLimit, shown, points)
    }
}

/** Uso atual da RAM, monitor opcional e histórico local. */
class RamActivity : BaseActivity() {
    private val vm by model(::RamViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Memória RAM")
        val card = ViewRamBinding.inflate(layoutInflater, page, true).also { it.wire(this) }
        page.card("Atualizar", "O monitor automático mede a cada 5 segundos e para quando você sai desta tela.", action = Action("Atualizar agora") { vm.refresh() })
        ViewSwitchBinding.inflate(layoutInflater, page, true).root.apply { text = "Atualizar automaticamente"; isSaveEnabled = false; isChecked = vm.auto; setOnCheckedChangeListener { _, on -> vm.auto = on } }
        page.section("Histórico de uso")
        val h = ViewRamHistoryBinding.inflate(layoutInflater, page, true)
        val ids = listOf(h.live.id, h.day.id, h.week.id, h.month.id)
        h.range.check(ids[vm.range.ordinal])
        h.range.addOnButtonCheckedListener { _, id, on -> if (on) vm.pick(Range.entries[ids.indexOf(id)]) }
        page.card("De onde vêm as medições", "São guardadas quando você abre o ClearDroid, quando usa este monitor e, se você ativar, na verificação periódica. Ficam no aparelho por 30 dias.",
            action = Action("Configurar alertas de memória") { startActivity(Intent(this, SettingsActivity::class.java)) })
        observe(vm.state) { s ->
            if (s == null) return@observe
            card.show(s.ram, s.limit)
            s.ram.free?.let { card.ramFacts.row("Sem uso nenhum", it.asSize()) }
            card.ramFacts.row("O Android considera pouca", "menos de ${s.ram.threshold.asSize()}")
            s.previous?.let { p ->
                val change = p.available - s.ram.available
                card.ramFacts.row("Variação do uso", if (abs(change) < 1_000_000) "Estável" else (if (change > 0) "▲ +" else "▼ −") + abs(change).asSize())
            }
            card.ramFacts.row("Usada pelo ClearDroid", s.own?.asSize() ?: "não informada")
            draw(h, s)
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) {
            vm.refresh()
            while (true) { delay(5_000); if (vm.auto) vm.refresh() }
        } }
    }

    private fun draw(h: ViewRamHistoryBinding, s: RamViewModel.State) {
        fun pct(p: RamSample) = if (p.total > 0) (p.total - p.available) * 100f / p.total else 0f
        val points = s.points.map { RamChart.Point(it.time, pct(it)) }
        val live = s.range == Range.LIVE
        val from = if (live) points.firstOrNull()?.time ?: s.ram.time else s.ram.time - s.range.ms
        h.chart.show(points, from, s.ram.time, if (live) Long.MAX_VALUE else s.range.ms / 12, if (live) "início" else if (s.range == Range.DAY) "há 24 h" else "há ${s.range.ms / Limits.DAY_MS} dias", "agora")
        val latest = points.lastOrNull()?.let { "${it.pct.toDouble().asPct()} em uso" } ?: "Nenhuma medição neste período"
        h.reading.text = latest
        h.chart.onPick = { h.reading.text = if (it == null) latest else "${it.pct.toDouble().asPct()} em uso · ${it.time.asDateTime()}" }
        h.chart.isVisible = points.isNotEmpty()
        val low = s.points.count { RamRules.pressure(it.total, it.available, it.low, s.limit).level != Level.INFO }
        h.caption.text = if (points.isEmpty()) "As medições aparecem conforme você usa o ClearDroid." else
            "${plural(points.size, "medição", "medições")}. Menor uso ${points.minOf { it.pct }.toDouble().asPct()}, média ${points.map { it.pct }.average().asPct()}, maior ${points.maxOf { it.pct }.toDouble().asPct()}. " +
                (if (low == 0) "Nenhuma com pouca memória." else "${plural(low, "medição", "medições")} com pouca memória.") + if (isTv) " Com o gráfico em foco, use as setas para os lados para ver cada valor." else " Toque no gráfico para ver cada valor."
        h.chart.contentDescription = "Gráfico do uso da RAM. ${h.caption.text}"
    }
}

fun ViewRamBinding.show(r: Ram, limit: Int) {
    ramPct.text = "${r.usedPct.asPct()} em uso"
    ramBar.show(r.total, listOf(R.color.brand to r.used)); ramBar.contentDescription = ramPct.text
    ramFacts.removeAllViews()
    ramFacts.row("Total", r.total.asSize()); ramFacts.row("Em uso", r.used.asSize()); ramFacts.row("Disponível", r.available.asSize())
    val p = RamRules.pressure(r, limit)
    ramFacts.row("Pressão de memória", (if (p.level == Level.INFO) "✓ " else "${p.level.symbol} ") + p.label)
    ramFacts.row("Atualizado", r.time.asDateTime())
}

fun ViewRamBinding.wire(a: BaseActivity) {
    ramAnalyze.setOnClickListener { a.startActivity(RamOptimizeActivity.analyze(a)) }
    ramOptimize.setOnClickListener { a.startActivity(Intent(a, RamOptimizeActivity::class.java)) }
    ramApps.setOnClickListener { a.startActivity(Intent(a, AppsActivity::class.java).putExtra(AppsActivity.RAM, true)) }
}
