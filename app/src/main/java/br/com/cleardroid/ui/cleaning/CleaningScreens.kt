package br.com.cleardroid.ui.cleaning

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import br.com.cleardroid.AppContainer
import br.com.cleardroid.R
import br.com.cleardroid.cleaner.CleanState
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.databinding.ActivityListBinding
import br.com.cleardroid.databinding.ActivityScanBinding
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.Origin
import br.com.cleardroid.domain.usecase.Tips
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.files.*
import br.com.cleardroid.ui.recommendations.RecommendationsActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** RF32: mostra exatamente o que será excluído, com motivo e local. */
class ConfirmActivity : BaseActivity() {
    private val vm by model(::FilesViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityListBinding.inflate(layoutInflater)
        setContentView(b.root)
        val smart = intent.getBooleanExtra(SMART, false)
        vm.mode = if (smart) FileMode.SMART else FileMode.SELECTED
        b.toolbar.title = if (smart) "Limpeza inteligente" else "Confirmar exclusão"
        back(b.toolbar) { finish() }
        b.filters.isVisible = false
        b.secondary.isVisible = true
        b.secondary.setOnClickListener { finish() }
        b.primary.setBackgroundColor(getColor(R.color.crit))
        b.primary.setTextColor(getColor(R.color.bg))
        val adapter = FileAdapter(false, vm::assess, { v, f -> thumb(vm, v, f) }, { f, on -> vm.select(f, on) }, { showFile(it, vm.assess(it)) })
        val layout = LinearLayoutManager(this)
        b.list.layoutManager = layout; b.list.adapter = adapter; b.list.itemAnimator = null
        b.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { if (layout.findLastVisibleItemPosition() > adapter.itemCount - 20) vm.more() }
        })
        var count = 0
        observe(vm.items) { it?.let(adapter::submit); if (smart && it?.isEmpty() == true) b.message.text = NOTHING }
        observe(vm.selection) {
            count = it.count
            b.message.text = when {
                smart && vm.items.value?.isEmpty() == true -> NOTHING
                smart && it.count == 0 -> "Nada está marcado e nada foi excluído. Escolha os itens ou use o atalho abaixo. Selecione o nome de um item para ver as notas e abri-lo."
                else -> "Os arquivos marcados serão excluídos para sempre. Não é possível desfazer. Desmarque o que quiser manter." +
                    if (Compat.systemDelete) " Para fotos, vídeos e áudios, o Android pedirá mais uma confirmação." else ""
            }
            b.total.text = "${plural(it.count, "item", "itens")}\n${it.bytes.asSize()} (estimativa)"
            b.primary.isEnabled = it.count > 0
            b.primary.text = if (smart) "Autorizar e excluir" else "Excluir ${it.count}"
        }
        observe(vm.refused) { adapter.notifyDataSetChanged(); toast("Mantenha ao menos uma cópia de cada grupo.") }
        fun start() {
            b.primary.isEnabled = false
            container.cleaning.start(count)
            startActivity(Intent(this, CleaningActivity::class.java)); finish()
        }
        b.primary.setOnClickListener {
            lifecycleScope.launch {
                val delicate = vm.delicate()
                if (delicate.isEmpty()) start()
                else MaterialAlertDialogBuilder(this@ConfirmActivity).setTitle("Confira ${plural(delicate.size, "item", "itens")} com atenção")
                    .setMessage("Podem ser arquivos pessoais ou importantes:\n\n" + delicate.take(8).joinToString("\n") { "• ${it.name}: ${vm.assess(it).reason.lowercase()}" } +
                        (if (delicate.size > 8) "\n• e mais ${delicate.size - 8}" else "") + "\n\nA exclusão é definitiva.")
                    .setPositiveButton("Excluir mesmo assim") { _, _ -> start() }.setNegativeButton("Revisar", null).present()
            }
        }
        if (smart) observe(combine(vm.safest, vm.selection, ::Pair)) { (safe, selected) ->
            b.extra.isVisible = safe.isNotEmpty() || selected.count > 0
            b.extra.text = if (selected.count > 0) "Desmarcar todos" else "Marcar os mais seguros (${safe.size}, ${safe.sumOf { it.size }.asSize()})"
            b.extra.setOnClickListener { if (selected.count > 0) vm.clearSelection() else vm.markSafest() }
        }
        if (savedInstanceState == null) { if (smart) vm.clearSelection() else vm.reload() }
    }

    companion object {
        private const val SMART = "smart"
        private const val NOTHING = "Nenhuma sugestão. Não encontramos cópias idênticas, temporários nem instaladores nas áreas que o ClearDroid pode ver."
        /** Abre as sugestões da Limpeza inteligente, que dependem da escolha e da autorização do usuário. */
        fun smart(context: Context) = Intent(context, ConfirmActivity::class.java).putExtra(SMART, true)
    }
}

class CleaningActivity : BaseActivity() {
    private val consent = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { container.cleaning.onConsent(it.resultCode == RESULT_OK) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val b = ActivityScanBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        b.note.text = "Cada exclusão é conferida antes de contar como concluída."
        b.step.isVisible = false; b.cancel.isVisible = false
        b.cancel.text = "Voltar"; b.cancel.setOnClickListener { finish() }
        onBackPressedDispatcher.addCallback(this) { if (!container.cleaning.busy) finish() }
        observe(container.cleaning.state) { s ->
            when (s) {
                is CleanState.Running -> {
                    b.title.text = "Excluindo os itens escolhidos"
                    b.detail.text = "${s.done} de ${s.total}"
                    b.progress.setProgressCompat(if (s.total > 0) s.done * 100 / s.total else 0, false)
                }
                is CleanState.Consent -> {
                    b.title.text = "Aguardando sua confirmação"; b.detail.text = "Responda à janela do Android para continuar."
                    if (container.cleaning.takeConsent()) runCatching { consent.launch(IntentSenderRequest.Builder(s.sender).build()) }.onFailure { container.cleaning.onConsent(false) }
                }
                is CleanState.Done -> {
                    container.cleaning.reset()
                    startActivity(Intent(this, CleanupResultActivity::class.java).putExtra(CleanupResultActivity.ID, s.cleanupId)); finish()
                }
                is CleanState.Failed -> { container.cleaning.reset(); b.title.text = "A limpeza parou"; b.detail.text = s.message; b.cancel.isVisible = true }
                CleanState.Idle -> if (b.title.text.isEmpty()) finish()
            }
        }
    }
}

class CleanupViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun load(id: Long) = c.history.cleanup(id)?.let { it to c.history.items(id, SHOWN) }
    companion object { const val SHOWN = 200 }
}

/** RF18, RF19 e RF33: resultado real e comparação antes e depois. */
class CleanupResultActivity : BaseActivity() {
    private val vm by model(::CleanupViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Resultado da limpeza")
        lifecycleScope.launch {
            val (c, items) = vm.load(intent.getLongExtra(ID, 0)) ?: run { page.note("Este registro não existe mais."); return@launch }
            page.note(c.time.asDateTime())
            val problems = c.failed + c.skipped
            page.card(when {
                !c.finished -> "Limpeza interrompida"
                c.removed == 0 -> "Nenhum arquivo foi removido"
                else -> "${c.bytes.asSize()} liberados"
            }, "${plural(c.removed, "arquivo removido", "arquivos removidos")}\n${plural(c.failed, "falha", "falhas")}\n${plural(c.skipped, "ignorado", "ignorados")}" +
                if (!c.finished) "\n\nO processo parou antes do fim. Estes números mostram só o que foi confirmado." else "",
                when { !c.finished -> "▲ Incompleta"; problems > 0 -> "▲ Concluída com ressalvas"; else -> "✓ Concluída" },
                if (!c.finished || problems > 0) R.color.warn else R.color.brand)
            if (c.categories.isNotEmpty()) page.row("Removidos por categoria", c.categories)
            if (c.finished) tip(page, Tips.cleaning(Origin.entries.firstOrNull { it.name == c.origin }, c.originBytes, c.bytes, isTv))
            if (c.finished) {
                page.section("Antes e depois")
                page.row("Armazenamento livre antes", c.freeBefore.asPreciseSize())
                page.row("Armazenamento livre depois", c.freeAfter.asPreciseSize())
                page.row("Memória disponível antes", c.ramBefore.asPreciseSize())
                page.row("Memória disponível depois", c.ramAfter.asPreciseSize())
                page.note("A memória varia o tempo todo, com ou sem limpeza. O espaço livre também muda com o uso de outros aplicativos. Liberar espaço não garante, sozinho, um aparelho mais rápido.")
                page.section("Recomendações")
                page.card("Resolvidas", c.resolved.bullets("Nenhuma"))
                page.card("Pendentes", c.pending.bullets("Nenhuma"), action = if (c.pending.isEmpty()) null else Action("Ver recomendações") { startActivity(Intent(this@CleanupResultActivity, RecommendationsActivity::class.java)) })
            }
            page.section("Itens")
            if (items.isEmpty() && c.removed + c.failed + c.skipped > 0) page.note("Os nomes dos arquivos são apagados do histórico depois de 30 dias.")
            items.sortedBy { it.status != ItemStatus.FAILED }.forEach {
                page.card(it.name, "${it.size.asSize()} · ${it.reason}", when (it.status) { ItemStatus.REMOVED -> "✓ "; ItemStatus.FAILED -> "■ "; ItemStatus.SKIPPED -> "— " } + it.status.label,
                    when (it.status) { ItemStatus.REMOVED -> R.color.brand; ItemStatus.FAILED -> R.color.crit; ItemStatus.SKIPPED -> R.color.warn })
            }
            val total = c.removed + c.failed + c.skipped
            if (items.isNotEmpty() && total > items.size) page.note("Mostrando ${items.size} de $total itens.")
        }
    }

    private fun String.bullets(empty: String) = if (isEmpty()) empty else lines().joinToString("\n") { "• $it" }

    companion object { const val ID = "id" }
}
