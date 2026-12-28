package br.com.cleardroid.ui.ram

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.analyzer.apps.AppItem
import br.com.cleardroid.data.local.ActionEntity
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.*
import br.com.cleardroid.ui.apps.AppsActivity
import br.com.cleardroid.ui.apps.askUsageAccess
import br.com.cleardroid.ui.common.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RamOptimizeViewModel(private val c: AppContainer) : ViewModel() {
    class Start(val ram: Ram, val findings: List<RamFinding>, val apps: List<AppItem>, val usage: Boolean)
    class Result(val before: Ram, val after: Ram, val stopped: List<String>, val requested: List<String>)
    var start: Start? = null
    var result: Result? = null
    val requested = LinkedHashMap<String, String>()
    val canRequest get() = c.ram.canRequestStop

    suspend fun analyze(): Start = start ?: withContext(Dispatchers.IO) {
        val r = c.ram.read(); c.ram.record(r, 60_000)
        val s = c.preferences.settings.first()
        val d = c.device.read()
        val all = c.apps.list()
        val essential = c.ram.essential()
        // Só aplicativos instalados pelo usuário, ainda não parados e usados há pouco tempo (quando dá para saber).
        val apps = all.filter { !it.system && !it.stopped && it.pkg !in essential && (it.lastUsed == null || r.time - it.lastUsed < 3 * Limits.DAY_MS) }
            .sortedWith(compareByDescending<AppItem> { it.lastUsed ?: 0 }.thenBy { it.name }).take(20)
        val findings = RamRules.findings(r, s.ramLimit, c.history.ramSince(r.time - Limits.DAY_MS), s.limits.level(d), d.uptimeDays, if (c.device.hasBattery()) all.filter { it.unrestricted && !it.system }.map { it.name } else emptyList(), c.ram.own())
        Start(r, findings, apps, c.permissions.usageAccess()).also { start = it }
    }

    suspend fun stop(apps: List<AppItem>) = withContext(Dispatchers.IO) { apps.forEach { if (c.ram.requestStop(it.pkg)) requested[it.pkg] = it.name } }
    fun stoppedNow() = start?.apps.orEmpty().filter { c.ram.stopped(it.pkg) }

    suspend fun finish(): Result = result ?: withContext(Dispatchers.IO) {
        delay(1_500) // o Android leva um instante para devolver a memória
        val s = analyze(); val after = c.ram.read(); c.ram.record(after, 0)
        val stopped = stoppedNow()
        Result(s.ram, after, stopped.map { it.name }, requested.filterKeys { p -> stopped.none { it.pkg == p } }.values.toList()).also {
            result = it
            c.history.addAction(ActionEntity(time = after.time, title = "Otimização de memória", result = "Disponível antes: ${it.before.available.asPreciseSize()}. Depois: ${it.after.available.asPreciseSize()}. " +
                "${plural(it.stopped.size, "aplicativo encerrado", "aplicativos encerrados")} por você; ${plural(it.requested.size, "pedido enviado", "pedidos enviados")} ao Android."))
        }
    }
}

/** Análise da memória e, se o usuário quiser, ações que ele escolhe e confirma. Nada é encerrado sozinho. */
class RamOptimizeActivity : BaseActivity() {
    private val vm by model(::RamOptimizeViewModel)
    private lateinit var page: LinearLayout
    private val only get() = intent.getBooleanExtra(ONLY, false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        page = scrollScreen(if (only) "Análise da memória" else "Otimizar memória")
        page.note("Consultando a memória…")
    }

    override fun onResume() { super.onResume(); lifecycleScope.launch { vm.result?.let { report(it) } ?: render(vm.analyze()) } }

    private fun render(s: RamOptimizeViewModel.Start) {
        page.redraw()
        page.note("${s.ram.usedPct.asPct()} em uso, ${s.ram.available.asSize()} disponíveis às ${s.ram.time.asTime()}. Nada foi encerrado.")
        s.findings.forEach { f -> page.card(f.title, f.body, f.level.badge, f.level.color, f.target?.let(::action)) }
        if (only) {
            page.card("Quer agir?", "Escolha você mesmo o que encerrar. O ClearDroid não encerra nada por conta própria.", action = Action("Otimizar memória") { startActivity(Intent(this, RamOptimizeActivity::class.java)); finish() })
            return
        }
        page.section("Aplicativos que você pode encerrar")
        page.note("O Android não informa quanta memória cada aplicativo usa, nem quais estão ativos agora. " + (if (s.usage) "Estes foram usados nos últimos 3 dias." else "Com o acesso aos dados de uso, mostramos só os usados recentemente.") +
            " Encerre só o que não precisa: ao reabrir, o aplicativo gasta mais bateria, e avisos dele podem atrasar.")
        if (!s.usage) page.card("Mostrar só os recentes", "Permissão opcional.", action = Action("Permitir acesso aos dados de uso") { vm.start = null; askUsageAccess() })
        val stopped = vm.stoppedNow().map { it.pkg }.toSet()
        if (s.apps.isEmpty()) page.note("Nenhum aplicativo para sugerir.")
        else if (vm.canRequest) page.card(plural(s.apps.size, "aplicativo", "aplicativos"), if (vm.requested.isEmpty()) "Você escolhe quais. O pedido vale só para o que está em segundo plano." else "Pedidos enviados: ${vm.requested.values.joinToString()}.",
            action = Action("Escolher aplicativos") { choose(s.apps) })
        else {
            page.note("A partir do Android 14, só você pode encerrar outros aplicativos: abra as informações e escolha Forçar parada.")
            s.apps.take(8).forEach { a -> page.card(a.name, a.lastUsed?.takeIf { it > 0 }?.let { "Último uso: ${it.asDateTime()}" } ?: "", if (a.pkg in stopped) "✓ Encerrado por você" else null, br.com.cleardroid.R.color.brand,
                if (a.pkg in stopped) null else Action("Abrir informações") { appDetails(a.pkg) }) }
        }
        page.card("Terminou?", "Medimos a memória de novo e mostramos o que realmente aconteceu.", action = Action("Ver resultado") {
            page.redraw(); page.note("Medindo de novo…")
            lifecycleScope.launch { report(vm.finish()) }
        })
    }

    private fun action(t: RamTarget) = when (t) {
        RamTarget.APPS -> Action("Ver aplicativos") { startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.RAM, true)) }
        RamTarget.UNRESTRICTED -> Action("Ver economia de bateria") { open(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        RamTarget.STORAGE -> Action("Ver armazenamento") { startActivity(br.com.cleardroid.ui.dashboard.DashboardActivity.at(this, Tab.FILES)) }
        RamTarget.RESTART -> Action("Como reiniciar") { go(Destination.RESTART) }
    }

    private fun choose(apps: List<AppItem>) {
        val marked = BooleanArray(apps.size)
        MaterialAlertDialogBuilder(this).setTitle("Marque o que quer encerrar").setMultiChoiceItems(apps.map { it.name }.toTypedArray(), marked) { _, i, on -> marked[i] = on }
            .setPositiveButton("Continuar") { _, _ ->
                val chosen = apps.filterIndexed { i, _ -> marked[i] }
                if (chosen.isEmpty()) toast("Nenhum aplicativo marcado.")
                else MaterialAlertDialogBuilder(this).setTitle("Encerrar em segundo plano?").setMessage(chosen.joinToString("\n") { "• ${it.name}" } + "\n\nSe algum estiver tocando música, baixando ou recebendo mensagens, isso pode ser interrompido. O que não foi salvo pode se perder.")
                    .setPositiveButton("Encerrar") { _, _ -> lifecycleScope.launch { vm.stop(chosen); render(vm.analyze()) } }.setNegativeButton("Voltar", null).present()
            }.setNegativeButton("Voltar", null).present()
    }

    private suspend fun report(r: RamOptimizeViewModel.Result) {
        page.redraw()
        val gain = r.after.available - r.before.available
        val acted = r.stopped.isNotEmpty() || r.requested.isNotEmpty()
        page.card(when {
            !acted -> "Nenhum aplicativo foi encerrado"
            gain >= Tips.RAM_GAIN -> "${gain.asSize()} a mais disponíveis"
            else -> "Sem ganho relevante de memória"
        }, if (!acted) "Qualquer diferença entre as medições é a variação normal do Android." else "A memória varia o tempo todo, e o Android pode reabrir aplicativos. Por isso, não dá para atribuir toda a diferença a esta ação.", "Resultado")
        tip(page, Tips.ram(r.stopped.size, r.requested.size, gain, container.device.hasBattery()))
        page.section("Memória disponível")
        page.row("Antes", r.before.available.asPreciseSize()); page.row("Depois", r.after.available.asPreciseSize())
        page.section("O que foi feito")
        page.card("Encerrados por você", if (r.stopped.isEmpty()) "Nenhum" else r.stopped.joinToString("\n") { "• $it" } + "\n\nConfirmado pelo Android. Voltam a funcionar quando você os abrir.")
        page.card("Pedidos enviados ao Android", if (r.requested.isEmpty()) "Nenhum" else r.requested.joinToString("\n") { "• $it" } + "\n\nO Android decide e não informa se cada um foi encerrado.")
        page.card("Recomendações apresentadas", vm.start?.findings.orEmpty().joinToString("\n") { "• ${it.title}" })
        page.card("Não disponível neste Android", "• Medir a memória de cada aplicativo" + if (vm.canRequest) "" else "\n• Encerrar outros aplicativos pelo ClearDroid")
    }

    companion object {
        private const val ONLY = "only"
        fun analyze(context: Context) = Intent(context, RamOptimizeActivity::class.java).putExtra(ONLY, true)
    }
}
