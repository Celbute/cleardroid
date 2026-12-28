package br.com.cleardroid.ui.results

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.data.local.ReportCodec
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.recommendations.RecommendationsActivity
import kotlinx.coroutines.launch

class ReportViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun load(id: Long) = c.history.scan(id)?.let { ReportCodec.decode(it.json) }
}

/** Relatório de diagnóstico (RF17) e resultados por gravidade (RF31). */
class ReportActivity : BaseActivity() {
    private val vm by model(::ReportViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Resultado da análise")
        lifecycleScope.launch {
            val r = vm.load(intent.getLongExtra(ID, 0))
            if (r == null) { page.note("Este relatório não existe mais."); return@launch }
            page.note("${r.kind.label} · ${r.time.asDateTime()}\n${r.device.manufacturer} ${r.device.model} · Android ${r.device.release}")
            page.card("${r.score.total} de 100 · ${r.score.label}", r.score.factors.joinToString("\n\n") {
                "${it.name}: ${it.value?.let { v -> "$v de 100" } ?: "não avaliada"} (peso ${it.weight}%)\n${it.reason}"
            } + "\n\nIndica a condição medida agora. Não é um teste de velocidade.", "Condição do dispositivo")

            page.section("O que pode causar lentidão")
            if (r.causes.isEmpty()) page.note("Nenhum sinal de problema nos itens verificados. A lentidão ainda pode ter causas que o Android não permite medir.")
            else page.note("São causas possíveis, não certezas.")
            r.causes.forEach {
                page.card(it.title, "${it.description}\n\nO que foi visto: ${it.evidence}\n\nEfeito provável: ${it.impact}\n\nO que fazer: ${it.action}\n\n" +
                    if (it.byApp) "Você escolhe os itens e o ClearDroid executa." else "Depende de você, nas configurações do Android ou no aparelho.", it.level.badge, it.level.color)
            }

            page.section("Recomendações")
            page.card(plural(r.recommendations.size, "recomendação", "recomendações"), r.recommendations.joinToString("\n") { "• ${it.problem}" },
                action = if (r.recommendations.isEmpty()) null else Action("Ver passo a passo") { startActivity(Intent(this@ReportActivity, RecommendationsActivity::class.java)) })

            page.section("Armazenamento e memória")
            page.row("Armazenamento total", r.device.storageTotal.asSize())
            page.row("Usado", r.device.storageUsed.asSize())
            page.row("Livre", r.device.storageFree.asSize())
            page.row("Memória disponível", "${r.device.ramAvailable.asSize()} de ${r.device.ramTotal.asSize()}")
            r.files?.let { f ->
                page.section("Arquivos acessíveis")
                f.categories.sortedByDescending { it.bytes }.forEach { page.row("${it.category.label} (${it.count})", it.bytes.asSize()) }
                page.row("Pasta Downloads (${f.downloadsCount}, já contados acima)", f.downloadsBytes.asSize())
                page.row("Talvez recuperável (estimativa)", f.recoverable.asSize())
                page.note("A estimativa soma cópias excedentes, instaladores e temporários. Nada foi liberado ainda.")
            }

            page.section("O que foi verificado")
            r.checks.forEach { page.card(it.name, it.note, when (it.status) { CheckStatus.DONE -> "✓ "; CheckStatus.LIMITED -> "▲ "; CheckStatus.UNSUPPORTED -> "— " } + it.status.label) }
        }
    }

    companion object { const val ID = "id" }
}
