package br.com.cleardroid.ui.apps

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import br.com.cleardroid.AppContainer
import br.com.cleardroid.analyzer.apps.AppItem
import br.com.cleardroid.analyzer.apps.Usage
import br.com.cleardroid.databinding.ActivityListBinding
import br.com.cleardroid.databinding.ItemFileBinding
import br.com.cleardroid.data.local.CountBytes
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.AppScope
import br.com.cleardroid.ui.common.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class AppsViewModel(private val c: AppContainer) : ViewModel() {
    val items = MutableStateFlow<List<AppItem>?>(null)
    /** Quantidade e tamanho dos arquivos acessíveis, por pacote. */
    var files = emptyMap<String, CountBytes>(); private set
    fun load() { viewModelScope.launch(Dispatchers.IO) {
        val list = c.apps.list(); val rows = c.appFiles.all()
        files = list.associate { a -> a.pkg to c.appFiles.of(AppScope(a.pkg, a.name), rows).let { f -> CountBytes(f.sumOf { it.count }, f.sumOf { it.bytes }) } }
        items.value = list
    } }
}

class AppsActivity : BaseActivity() {
    private val vm by model(::AppsViewModel)
    private lateinit var b: ActivityListBinding
    private var filter: Usage? = null
    private var order = Order.SIZE
    private val battery by lazy { container.device.hasBattery() }

    private enum class Order(val label: String, val by: Comparator<AppItem>) {
        SIZE("Maiores primeiro", compareByDescending { it.bytes }), CACHE("Maior cache", compareByDescending { it.cache ?: 0 }), UNUSED("Menos usados", compareBy { it.lastUsed ?: 0 }), RECENT("Usados há pouco", compareByDescending { it.lastUsed ?: 0 })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityListBinding.inflate(layoutInflater)
        setContentView(b.root)
        val ram = intent.getBooleanExtra(RAM, false)
        if (savedInstanceState == null && ram) order = Order.RECENT
        b.toolbar.title = if (ram) "Aplicativos e memória" else "Aplicativos"
        back(b.toolbar) { finish() }
        if (savedInstanceState == null && intent.getBooleanExtra(BY_CACHE, false)) order = Order.CACHE
        b.filter.setOnClickListener { choose("Uso", listOf("Todos") + Usage.entries.map { it.label }, filter?.let { it.ordinal + 1 } ?: 0) { filter = Usage.entries.getOrNull(it - 1); show() } }
        b.sort.setOnClickListener { choose("Ordenar por", Order.entries.map { it.label }, order.ordinal) { order = Order.entries[it]; show() } }
        b.bottom.isVisible = false
        b.message.text = "Carregando…"
        b.extra.text = "Permitir acesso aos dados de uso"
        b.extra.setOnClickListener { askUsageAccess() }
        b.list.layoutManager = LinearLayoutManager(this)
        observe(vm.items) { show() }
    }

    private fun show() {
            val list = vm.items.value ?: return
            val access = container.permissions.usageAccess()
            b.extra.isVisible = !access
            b.filters.isVisible = access
            b.filter.text = filter?.label ?: "Todos os usos"; b.sort.text = order.label
            val shown = list.filter { filter == null || it.usage == filter }.sortedWith(order.by)
            b.message.text = "${plural(shown.size, "aplicativo", "aplicativos")}. " + when {
                intent.getBooleanExtra(RAM, false) -> "O Android não informa quanta memória cada aplicativo usa nem se ele está ativo agora. Escolha um para abrir as informações e, se quiser, forçar a parada."
                !access -> "Sem o acesso opcional aos dados de uso, o tamanho mostrado é só o do instalador."
                list.none { it.fullSize } -> "Nesta versão do Android, o tamanho mostrado é só o do instalador."
                else -> "O tamanho inclui dados e cache. Total em cache: ${list.sumOf { it.cache ?: 0 }.asSize()}. Ocupar espaço não significa gastar bateria ou processador."
            }
            b.list.adapter = Adapter(shown)
    }

    private fun choose(title: String, options: List<String>, current: Int, pick: (Int) -> Unit) {
        MaterialAlertDialogBuilder(this).setTitle(title).setSingleChoiceItems(options.toTypedArray(), current) { d, i -> d.dismiss(); pick(i) }.present()
    }

    override fun onResume() { super.onResume(); vm.load() }

    private inner class Adapter(val list: List<AppItem>) : RecyclerView.Adapter<Holder>() {
        override fun getItemCount() = list.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = Holder(ItemFileBinding.inflate(LayoutInflater.from(p.context), p, false)).also { it.b.group.isVisible = false; it.b.check.isVisible = false }
        override fun onBindViewHolder(h: Holder, i: Int) {
            val a = list[i]
            h.b.name.text = a.name
            h.b.detail.text = listOfNotNull(listOfNotNull(a.category, a.usage?.label).joinToString(" · ").ifEmpty { null }, if (intent.getBooleanExtra(RAM, false)) a.stateText() + if (a.unrestricted && battery) " · sem restrição de bateria" else "" else null,
                vm.files[a.pkg]?.takeIf { it.count > 0 }?.let { "Arquivos acessíveis: ${it.count} (${it.bytes.asSize()})" }, if (a.fullSize && a.bytes >= Limits.LARGE_APP) "Alto consumo de armazenamento" else null, a.cache?.let { "Cache: ${it.asSize()}" }, "Instalado em ${a.installed.asDate()}").joinToString("\n") + if (a.lastUsed != null) "\nÚltimo uso: ${a.useText()}" else ""
            h.b.size.text = a.bytes.asSize()
            h.b.icon.setImageDrawable(runCatching { packageManager.getApplicationIcon(a.pkg) }.getOrNull())
            h.b.row.setOnClickListener { startActivity(Intent(this@AppsActivity, AppDetailActivity::class.java).putExtra(AppDetailActivity.PKG, a.pkg).putExtra(AppDetailActivity.LABEL, a.name)) }
        }
    }
    private class Holder(val b: ItemFileBinding) : RecyclerView.ViewHolder(b.root)

    companion object { const val BY_CACHE = "cache"; const val RAM = "ram" }
}

fun AppItem.useText() = when (lastUsed) { null -> "sem acesso a essa informação"; 0L -> "nenhum registrado em ${Limits.OLD_DAYS} dias"; else -> lastUsed.asDate() }
fun AppItem.stateText() = if (stopped) "Parado até você abrir" else "Pode estar em segundo plano"

fun BaseActivity.askUsageAccess() {
    MaterialAlertDialogBuilder(this).setTitle("Acesso aos dados de uso")
        .setMessage("Mostra o tamanho completo dos aplicativos e há quanto tempo você não os usa. É opcional e nada sai do aparelho.\n\nNa próxima tela, escolha ClearDroid e ative a permissão.")
        .setPositiveButton("Abrir configurações") { _, _ -> open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        .setNegativeButton("Agora não", null).present()
}
