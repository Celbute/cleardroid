package br.com.cleardroid.ui.dashboard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.R
import br.com.cleardroid.data.local.ReportCodec
import br.com.cleardroid.databinding.ActivityDashboardBinding
import br.com.cleardroid.databinding.ViewRamBinding
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.ui.apps.AppsActivity
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.history.HistoryActivity
import br.com.cleardroid.domain.usecase.Ram
import br.com.cleardroid.domain.usecase.RamRules
import br.com.cleardroid.ui.ram.*
import br.com.cleardroid.ui.cleaning.CleanPage
import br.com.cleardroid.ui.storage.StoragePage
import br.com.cleardroid.ui.recommendations.RecommendationsActivity
import br.com.cleardroid.ui.results.ReportActivity
import br.com.cleardroid.ui.scan.ScanActivity
import br.com.cleardroid.ui.settings.DeviceActivity
import br.com.cleardroid.ui.settings.PrivacyActivity
import br.com.cleardroid.ui.settings.SettingsActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class DashboardViewModel(private val c: AppContainer) : ViewModel() {
    data class State(val device: DeviceInfo, val scanId: Long?, val report: Report?, val limits: StorageLimits, val ram: Ram, val ramLimit: Int)
    private val device = MutableStateFlow<Pair<DeviceInfo, Ram>?>(null)
    val state = combine(device.filterNotNull(), c.history.latest(), c.preferences.settings) { (d, r), s, p -> State(d, s?.id, s?.let { ReportCodec.decode(it.json) }, p.limits, r, p.ramLimit) }.flowOn(Dispatchers.Default)
    fun refresh() { viewModelScope.launch(Dispatchers.IO) { val r = c.ram.read(); device.value = c.device.read() to r; c.ram.record(r, 5 * 60_000L) } }
    fun clearSelection() { c.scope.launch { if (!c.cleaning.busy) c.files.clearSelection() } }
}

/** Tela principal: as cinco abas do menu flutuante. As demais telas abrem por cima. */
class DashboardActivity : BaseActivity() {
    private val vm by model(::DashboardViewModel)
    private lateinit var b: ActivityDashboardBinding
    private lateinit var ram: ViewRamBinding
    private lateinit var pages: Map<Tab, TabPage>
    private var tab = Tab.HOME
    private val toHome = object : OnBackPressedCallback(false) { override fun handleOnBackPressed() { select(Tab.HOME); if (isTv) b.tabs.focusOn(Tab.HOME) } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityDashboardBinding.inflate(layoutInflater)
        setContentView(b.root)
        if (savedInstanceState == null) vm.clearSelection() // nada fica pré-marcado entre usos
        b.home.scan.setOnClickListener { startActivity(Intent(this, ScanActivity::class.java)) }
        listOf(b.clean to Tab.CLEAN, b.files to Tab.FILES, b.device to Tab.DEVICE, b.more to Tab.MORE).forEach { (p, t) -> p.title.setText(t.label) }
        ram = ViewRamBinding.inflate(layoutInflater, b.device.content, true).also { it.wire(this) }
        devicePage(b.device.content)
        pages = mapOf(Tab.CLEAN to CleanPage(this, b.clean.content), Tab.FILES to StoragePage(this, b.files.content), Tab.MORE to MorePage(this, b.more.content))
        b.tabs.onPick = { t -> if (t == tab) root(t).smoothScrollTo(0, 0) else select(t) }
        onBackPressedDispatcher.addCallback(this, toHome)
        tab = Tab.entries[savedInstanceState?.getInt(TAB) ?: intent.getIntExtra(TAB, 0)]
        select(tab, animate = false, load = false) // os dados vêm em onResume
        if (isTv) if (tab == Tab.HOME) b.home.scan.requestFocus() else b.tabs.focusOn(tab)
        observe(vm.state, ::render)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(TAB)) select(Tab.entries[intent.getIntExtra(TAB, 0)], animate = false, load = false)
    }
    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt(TAB, tab.ordinal) }
    override fun onResume() { super.onResume(); load() }

    private fun root(t: Tab) = when (t) { Tab.HOME -> b.home.root; Tab.CLEAN -> b.clean.root; Tab.FILES -> b.files.root; Tab.DEVICE -> b.device.root; Tab.MORE -> b.more.root }
    private fun load() { vm.refresh(); pages[tab]?.show() }

    private fun select(t: Tab, animate: Boolean = true, load: Boolean = true) {
        tab = t; toHome.isEnabled = t != Tab.HOME
        Tab.entries.forEach { root(it).isVisible = it == t }
        if (animate) root(t).apply { alpha = 0f; animate().alpha(1f).setDuration(150).start() }
        b.tabs.select(t, animate)
        if (load) load()
    }

    private fun render(s: DashboardViewModel.State) {
        ram.show(s.ram, s.ramLimit)
        val b = b.home
        val d = s.device
        b.deviceName.text = "${d.manufacturer} ${d.model} · Android ${d.release}"
        b.storageFree.text = "${d.storageFree.asSize()} livres"
        b.storageDetail.text = "${d.storageUsed.asSize()} usados de ${d.storageTotal.asSize()} (${(100 - d.storageFreePct).asPct()})"
        val f = s.report?.files
        fun bytes(vararg c: Category) = f?.categories.orEmpty().filter { it.category in c }.sumOf { it.bytes }
        val groups = listOf(
            Triple("Imagens", R.color.cat_image, bytes(Category.IMAGE)), Triple("Vídeos", R.color.cat_video, bytes(Category.VIDEO)),
            Triple("Áudios", R.color.cat_audio, bytes(Category.AUDIO)), Triple("Documentos", R.color.cat_doc, bytes(Category.DOCUMENT)),
            Triple("Outros arquivos", R.color.cat_other, bytes(Category.APK, Category.ARCHIVE, Category.TEMP, Category.OTHER)))
        val known = groups.sumOf { it.third }
        b.storageBar.show(d.storageTotal, groups.map { it.second to it.third } + (R.color.cat_rest to (d.storageUsed - known).coerceAtLeast(0)))
        b.storageBar.contentDescription = b.storageDetail.text
        b.legend.isVisible = known > 0
        b.legend.text = android.text.SpannableStringBuilder().apply {
            (groups.filter { it.third > 0 } + Triple("Aplicativos e sistema", R.color.cat_rest, (d.storageUsed - known).coerceAtLeast(0))).forEach { (name, color, size) ->
                append("■\u00A0", android.text.style.ForegroundColorSpan(getColor(color)), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                append("$name ${size.asSize()}   ".replace(' ', '\u00A0').trimEnd('\u00A0')).append("    ")
            }
        }
        b.lastScan.text = s.report?.let { "Última análise: ${it.time.asDateTime()}" } ?: "Nenhuma análise feita ainda"

        b.facts.redraw()
        b.facts.row("Nível de ocupação", s.limits.level(d).let { if (it == Level.INFO) "✓ Normal" else it.badge })
        val p = RamRules.pressure(s.ram, s.ramLimit)
        b.facts.row("Memória RAM", "${s.ram.usedPct.asPct()} em uso · " + if (p.level == Level.INFO) "✓ ${p.label}" else "${p.level.symbol} ${p.label}")
        b.facts.row("Condição do dispositivo", s.report?.score?.let { "${it.total} de 100 · ${it.label}" } ?: "Analise para calcular")
        b.facts.row("Talvez recuperável (estimativa)", when { s.report == null -> "Analise para calcular"; f == null -> "Sem acesso aos arquivos"; else -> f.recoverable.asSize() })

        b.links.redraw()
        val n = s.report?.recommendations?.size ?: 0
        b.links.link(getString(R.string.recommendations) + if (n > 0) " ($n)" else "") { startActivity(Intent(this, RecommendationsActivity::class.java)) }
        s.scanId?.let { id -> b.links.link(getString(R.string.last_report)) { startActivity(Intent(this, ReportActivity::class.java).putExtra(ReportActivity.ID, id)) } }
    }

    private fun devicePage(page: LinearLayout) {
        page.link("Monitor e histórico da memória") { startActivity(Intent(this, RamActivity::class.java)) }
        page.section(getString(R.string.apps))
        page.link("Todos os aplicativos") { startActivity(Intent(this, AppsActivity::class.java)) }
        page.link("Cache dos aplicativos") { startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.BY_CACHE, true)) }
        page.section("Sobre o aparelho")
        page.link("Informações do aparelho") { startActivity(Intent(this, DeviceActivity::class.java)) }
    }

    companion object {
        private const val TAB = "tab"
        /** Volta à tela principal, já na aba pedida. */
        fun at(context: Context, tab: Tab) = Intent(context, DashboardActivity::class.java).putExtra(TAB, tab.ordinal).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}

/** O que não é do dia a dia: registros, ajustes e privacidade. */
class MorePage(a: BaseActivity, page: LinearLayout) : TabPage(a, page) {
    override fun show() {
        if (page.childCount > 0) return
        fun item(title: String, body: String, button: String, screen: Class<*>) = page.card(title, body, action = Action(button) { a.startActivity(Intent(a, screen)) })
        item(a.getString(R.string.history), "Análises feitas, limpezas e espaço liberado.", "Abrir histórico", HistoryActivity::class.java)
        item(a.getString(R.string.settings), "Tema, permissões, pastas, limites, análise agendada e avisos.", "Abrir configurações", SettingsActivity::class.java)
        item("Privacidade", "O que o ClearDroid lê, guarda e nunca faz.", "Ler política", PrivacyActivity::class.java)
        page.note("ClearDroid ${a.packageManager.getPackageInfo(a.packageName, 0).versionName}")
    }
}
