package br.com.cleardroid.ui.apps

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.AppContainer
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.AppScope
import br.com.cleardroid.ui.common.*
import br.com.cleardroid.ui.files.FilesActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppDetailViewModel(private val c: AppContainer) : ViewModel() {
    suspend fun load(pkg: String) = withContext(Dispatchers.IO) {
        c.apps.one(pkg)?.let { it to c.appFiles.of(AppScope(it.pkg, it.name), c.appFiles.all()) }
    }
}

/** Informações, arquivos acessíveis e cache de um aplicativo. */
class AppDetailActivity : BaseActivity() {
    private val vm by model(::AppDetailViewModel)
    private lateinit var page: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); page = scrollScreen(intent.getStringExtra(LABEL) ?: "Aplicativo") }

    override fun onResume() { super.onResume(); lifecycleScope.launch {
        val (a, folders) = vm.load(intent.getStringExtra(PKG).orEmpty()) ?: run { finish(); return@launch }
        page.redraw()
        page.card("Arquivos", if (folders.isEmpty()) "Abra para procurar os arquivos que este aplicativo compartilha." else "${plural(folders.sumOf { it.count }, "arquivo acessível", "arquivos acessíveis")}, ${folders.sumOf { it.bytes }.asSize()}. Não é o total que o aplicativo ocupa.",
            action = Action("Ver arquivos") { startActivity(Intent(this@AppDetailActivity, FilesActivity::class.java).putExtra(FilesActivity.APP, a.pkg).putExtra(FilesActivity.LABEL, a.name)) })
        page.card("Cache: ${a.cache?.asSize() ?: "não informado"}", "O Android só deixa você limpar o cache de outro aplicativo, na tela dele, em Armazenamento. Limpar cache é diferente de limpar dados, que apaga contas e conteúdo. O aplicativo pode abrir mais devagar por um tempo.",
            action = Action("Gerenciar cache nas configurações") { appDetails(a.pkg) })
        page.section("Informações")
        page.row("Tamanho", a.bytes.asSize() + if (a.fullSize) "" else " (só o instalador)")
        page.row("Pacote", a.pkg); a.category?.let { page.row("Categoria", it) }
        page.row("Instalado em", a.installed.asDate()); page.row("Último uso", a.useText())
        a.usage?.let { page.row("Frequência", it.label) }
        page.row("Estado", a.stateText()); if (container.device.hasBattery()) page.row("Economia de bateria", if (a.unrestricted) "Sem restrição" else "Ativa")
        if (!a.system) page.card("Desinstalar", "O Android pede a sua confirmação. Arquivos nas pastas compartilhadas podem continuar no aparelho.", action = Action("Desinstalar") { open(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", a.pkg, null))) })
    } }

    companion object { const val PKG = "pkg"; const val LABEL = "label" }
}
