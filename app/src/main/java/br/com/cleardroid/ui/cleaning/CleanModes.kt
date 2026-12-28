package br.com.cleardroid.ui.cleaning

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.analyzer.files.EmptyFolder
import br.com.cleardroid.analyzer.files.FileIdentity
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.Tips
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.files.FileMode
import br.com.cleardroid.ui.files.FilesActivity
import br.com.cleardroid.ui.scan.ScanActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CleanModesViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun cache() = withContext(Dispatchers.IO) { c.ownCache.size() }
    suspend fun clearCache() = withContext(Dispatchers.IO) { c.ownCache.clear() }
    suspend fun emptyFolders() = withContext(Dispatchers.IO) { c.emptyFolders.find() }
    suspend fun remove(f: List<EmptyFolder>) = withContext(Dispatchers.IO) { c.emptyFolders.remove(f) }
}

/** Limpeza rápida, inteligente e avançada. */
class CleanPage(a: BaseActivity, page: LinearLayout) : TabPage(a, page) {
    private val vm by a.model(::CleanModesViewModel)

    override fun show() = show(0)

    private fun show(freed: Long) { a.lifecycleScope.launch {
        val cache = vm.cache()
        page.redraw()
        page.card("Limpeza inteligente", "Analisa e mostra cópias idênticas, instaladores e temporários, cada um com motivo e nota de segurança. Você escolhe e autoriza.", "Recomendada",
            action = Action("Buscar sugestões") { a.startActivity(Intent(a, ScanActivity::class.java).putExtra(ScanActivity.SMART, true)) })
        page.card("Limpeza rápida", "Remove só o cache e os temporários do próprio ClearDroid: ${cache.asSize()} agora. Não toca nos seus arquivos.", "Muito segura",
            action = Action("Limpar agora") { a.lifecycleScope.launch {
                val n = vm.clearCache()
                if (n <= 0) a.toast("Não havia nada para liberar.")
                show(n)
            } })
        if (!a.tip(page, Tips.ownCache(freed), reveal = true) && freed > 0) a.toast("${freed.asSize()} liberados.")
        page.section("Escolher o que limpar")
        page.note("Listas da última análise. Você marca e confirma o que sai.")
        page.link("Duplicados") { a.files(FileMode.DUPLICATES) }
        page.link("Arquivos grandes") { a.files(FileMode.LARGE) }
        page.link("Arquivos antigos") { a.files(FileMode.OLD) }
        page.link("Downloads e temporários") { a.files(FileMode.DOWNLOADS) }
        page.link("Instaladores") { a.files(FileMode.INSTALLERS) }
        page.link("Pastas vazias") { emptyFolders() }
    } }

    private fun emptyFolders() {
        a.toast("Procurando pastas vazias…")
        a.lifecycleScope.launch {
            val found = vm.emptyFolders()
            if (a.isFinishing) return@launch
            if (found.isEmpty()) {
                MaterialAlertDialogBuilder(a).setTitle("Pastas vazias").setMessage("Nenhuma encontrada nas áreas que o ClearDroid pode ver. No Android 11 ou mais novo, só as pastas que você incluir em Configurações são verificadas.")
                    .setPositiveButton("Entendi", null).present()
                return@launch
            }
            val marked = BooleanArray(found.size)
            MaterialAlertDialogBuilder(a).setTitle("Pastas vazias: marque para excluir")
                .setMultiChoiceItems(found.map { it.path.removePrefix(FileIdentity.primary + "/") }.toTypedArray(), marked) { _, i, on -> marked[i] = on }
                .setPositiveButton("Excluir marcadas") { _, _ ->
                    val chosen = found.filterIndexed { i, _ -> marked[i] }
                    if (chosen.isEmpty()) a.toast("Nenhuma pasta marcada.") else a.lifecycleScope.launch {
                        val n = vm.remove(chosen)
                        a.toast("${plural(n, "pasta removida", "pastas removidas")}." + if (n < chosen.size) " ${chosen.size - n} não puderam ser removidas." else "")
                    }
                }.setNegativeButton("Voltar", null).present()
        }
    }
}

class FoldersViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun load() = withContext(Dispatchers.IO) { c.files.folders(100) to c.analyze.growth() }
}

/** Pastas acessíveis, da maior para a menor, com o crescimento desde uma análise anterior. */
class FoldersActivity : BaseActivity() {
    private val vm by model(::FoldersViewModel)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val page = scrollScreen("Pastas")
        lifecycleScope.launch {
            val (folders, growth) = vm.load()
            page.note(when {
                folders.isEmpty() -> "Faça uma análise para ver as pastas."
                growth == null -> "Da maior para a menor. O crescimento aparece quando houver análises completas em dias diferentes."
                growth.second.isEmpty() -> "Da maior para a menor. Nenhuma cresceu de forma incomum em ${plural(growth.first.toInt(), "dia", "dias")}."
                else -> "Da maior para a menor. Crescer não significa ter lixo."
            })
            val more = growth?.second.orEmpty().associate { it.first.location to it.second }
            folders.forEach { f ->
                page.card(f.location, "${plural(f.count, "arquivo", "arquivos")} · ${f.bytes.asSize()}", more[f.location]?.let { "▲ Cresceu ${it.asSize()}" }, br.com.cleardroid.R.color.warn,
                    Action("Ver arquivos") { startActivity(Intent(this@FoldersActivity, FilesActivity::class.java).putExtra(FilesActivity.FOLDER, f.location)) })
            }
        }
    }
}
