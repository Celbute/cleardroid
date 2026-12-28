package br.com.cleardroid.ui.recommendations

import android.os.Bundle
import androidx.lifecycle.ViewModel
import br.com.cleardroid.AppContainer
import br.com.cleardroid.data.local.ActionEntity
import br.com.cleardroid.data.local.ReportCodec
import br.com.cleardroid.domain.model.Recommendation
import br.com.cleardroid.ui.common.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class RecommendationsViewModel(private val c: AppContainer) : ViewModel() {
    enum class Step { OPENED, DONE, SKIPPED }
    private val steps = MutableStateFlow<Map<String, Step>>(emptyMap())
    val state = combine(c.history.latest(), steps) { s, st -> s?.let { ReportCodec.decode(it.json).recommendations }?.map { it to st[it.id] } }

    fun mark(r: Recommendation, step: Step) {
        steps.value += r.id to step
        val result = when (step) { Step.OPENED -> "Você abriu esta ação"; Step.DONE -> "Concluída, segundo você"; Step.SKIPPED -> "Você preferiu não fazer" }
        c.scope.launch { c.history.addAction(ActionEntity(time = System.currentTimeMillis(), title = r.problem, result = result)) }
    }
}

/** Otimização assistida (RF15): explica, pede confirmação, abre o destino e registra o resultado. */
class RecommendationsActivity : BaseActivity() {
    private val vm by model(::RecommendationsViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Recomendações")
        observe(vm.state) { list ->
            page.redraw()
            when {
                list == null -> page.note("Faça uma análise para receber recomendações.")
                list.isEmpty() -> page.note("Nenhuma recomendação pendente.")
                else -> page.note("Siga apenas o que fizer sentido para você. Nada é executado sem a sua confirmação.")
            }
            list?.forEach { (r, step) ->
                val body = "${r.explanation}\n\nBenefício esperado: ${r.benefit}\n\nRiscos e limites: ${r.risk}\n\n" + (r.assessment?.let { "${it.reason}.\n${it.summary}\n\n" } ?: "") +
                    if (r.byApp) "Feito pelo ClearDroid, com a sua escolha." else "Feito por você no Android."
                when (step) {
                    null -> page.card(r.problem, body, r.level.badge, r.level.color,
                        Action(r.action) { vm.mark(r, RecommendationsViewModel.Step.OPENED); go(r.target) }, Action("Agora não") { vm.mark(r, RecommendationsViewModel.Step.SKIPPED) })
                    RecommendationsViewModel.Step.OPENED -> page.card(r.problem, "Você conseguiu concluir?", "Em andamento",
                        action = Action("Concluí") { vm.mark(r, RecommendationsViewModel.Step.DONE) }, second = Action("Abrir de novo") { go(r.target) })
                    RecommendationsViewModel.Step.DONE -> page.card(r.problem, "Analise de novo para medir o resultado.", "✓ Concluída, segundo você")
                    RecommendationsViewModel.Step.SKIPPED -> page.card(r.problem, "Continua disponível para quando você quiser.", "Deixada para depois",
                        action = Action(r.action) { vm.mark(r, RecommendationsViewModel.Step.OPENED); go(r.target) })
                }
            }
        }
    }
}
