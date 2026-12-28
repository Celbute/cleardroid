package br.com.cleardroid.ui.storage

import android.content.Intent
import android.widget.LinearLayout
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.R
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.ui.apps.AppsActivity
import br.com.cleardroid.ui.cleaning.FoldersActivity
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.files.FileMode
import br.com.cleardroid.ui.files.FilesActivity
import br.com.cleardroid.ui.scan.ScanActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StorageViewModel(private val c: AppContainer) : ViewModel() {
    class State(val device: DeviceInfo, val categories: List<CategoryTotal>, val apps: Long?, val downloads: Long)
    suspend fun load() = withContext(Dispatchers.IO) {
        State(c.device.read(), c.files.categories(), c.apps.list().filter { it.fullSize }.takeIf { it.isNotEmpty() }?.sumOf { it.bytes }, c.files.downloads(Long.MAX_VALUE).bytes)
    }
}

/** Uso do armazenamento por categoria, com atalho para os arquivos de cada uma. */
class StoragePage(a: BaseActivity, page: LinearLayout) : TabPage(a, page) {
    private val vm by a.model(::StorageViewModel)

    override fun show() {
        a.lifecycleScope.launch {
            val s = vm.load(); val d = s.device
            page.redraw()
            val colors = mapOf(Category.IMAGE to R.color.cat_image, Category.VIDEO to R.color.cat_video, Category.AUDIO to R.color.cat_audio, Category.DOCUMENT to R.color.cat_doc)
            val known = s.categories.sumOf { it.bytes }
            page.row("Total", d.storageTotal.asSize()); page.row("Usado", "${d.storageUsed.asSize()} (${d.storageUsedPct.asPct()})"); page.row("Livre", d.storageFree.asSize())
            val bar = StorageBar(a, null)
            page.addView(bar, LinearLayout.LayoutParams(-1, (22 * a.resources.displayMetrics.density).toInt()).apply { bottomMargin = (16 * a.resources.displayMetrics.density).toInt() })
            bar.show(d.storageTotal, colors.map { (c, color) -> color to s.categories.filter { it.category == c }.sumOf { it.bytes } } +
                (R.color.cat_other to s.categories.filter { it.category !in colors }.sumOf { it.bytes }) + (R.color.cat_rest to (d.storageUsed - known).coerceAtLeast(0)))
            bar.contentDescription = "${d.storageUsedPct.asPct()} usados"
            fun link(name: String, bytes: Long, color: Int? = null, run: () -> Unit) = page.link(android.text.SpannableStringBuilder().apply {
                    if (color != null) append("■  ", android.text.style.ForegroundColorSpan(a.getColor(color)), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    append("$name · ${bytes.asSize()}" + if (d.storageTotal > 0) (bytes * 100.0 / d.storageTotal).let { p -> if (p < 0.1) " (menos de 0,1%)" else " (${String.format(java.util.Locale("pt", "BR"), "%.1f", p)}%)" } else "")
            }, run)
            page.link("Ver todos os arquivos") { a.files(FileMode.ALL) }
            page.link("Pastas e crescimento") { a.startActivity(Intent(a, FoldersActivity::class.java)) }
            page.section("Por categoria")
            if (s.categories.isEmpty()) page.card("Ainda sem dados", "Faça uma análise para ver as categorias.", action = Action(a.getString(R.string.scan_now)) { a.startActivity(Intent(a, ScanActivity::class.java)) })
            s.categories.sortedByDescending { it.bytes }.forEach { c ->
                link(c.category.label, c.bytes, colors[c.category] ?: R.color.cat_other) { a.startActivity(Intent(a, FilesActivity::class.java).putExtra(FilesActivity.CATEGORY, c.category.name)) }
            }
            if (s.downloads > 0) { link("Downloads", s.downloads) { a.files(FileMode.DOWNLOADS) }; page.note("Downloads já estão contados nas categorias acima.") }
            page.section("Aplicativos e sistema")
            link("Aplicativos e sistema", (d.storageUsed - known).coerceAtLeast(0), R.color.cat_rest) { a.startActivity(Intent(a, AppsActivity::class.java)) }
            page.note(s.apps?.let { "Desse total, ${it.asSize()} são dos aplicativos listados. " }.orEmpty() + "Inclui o Android e arquivos que o ClearDroid não pode ver.")
        }
    }
}
