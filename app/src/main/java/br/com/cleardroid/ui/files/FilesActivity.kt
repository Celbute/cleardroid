package br.com.cleardroid.ui.files

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.provider.DocumentsContract
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.ImageView
import androidx.appcompat.widget.SearchView
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.sqlite.db.SimpleSQLiteQuery
import br.com.cleardroid.AppContainer
import br.com.cleardroid.databinding.ActivityListBinding
import br.com.cleardroid.databinding.ItemFileBinding
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.R
import br.com.cleardroid.analyzer.files.AppFiles
import br.com.cleardroid.data.local.ExtensionCount
import br.com.cleardroid.domain.usecase.*
import br.com.cleardroid.ui.settings.SettingsActivity
import br.com.cleardroid.ui.cleaning.ConfirmActivity
import br.com.cleardroid.ui.common.*
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

enum class FileMode(val title: String, val where: String, val message: String) {
    ALL("Arquivos", "1", "Todos os arquivos acessíveis."),
    LARGE("Arquivos grandes", "size >= ${Limits.LARGE_FILE}", "Ser grande não significa ser lixo. Abra o item antes de decidir."),
    DUPLICATES("Duplicados", "dupGroup IS NOT NULL", "Arquivos com conteúdo idêntico. Uma cópia de cada grupo é sempre mantida."),
    INSTALLERS("Instaladores", "category = 'APK'", "Arquivos usados só para instalar aplicativos."),
    DOWNLOADS("Downloads e temporários", "(inDownloads = 1 OR category IN ('APK','ARCHIVE','TEMP'))", "Um arquivo antigo ainda pode ser importante. Confira cada um."),
    OLD("Arquivos antigos", "modified > 0 AND modified < ?", "A idade é só uma pista: fotos e documentos antigos podem ser importantes."),
    SMART("Limpeza inteligente", "(dupGroup IS NOT NULL OR category IN ('TEMP','APK') OR (category = 'ARCHIVE' AND inDownloads = 1 AND modified > 0 AND modified < ?))", ""),
    SELECTED("Selecionados", "selected = 1", ""),
}

enum class SortBy(val label: String, val sql: String) {
    SIZE("Maiores primeiro", "size DESC, dupGroup, id"), OLD("Mais antigos", "modified, id"), NEW("Mais recentes", "modified DESC, id"),
    NAME("Nome", "name COLLATE NOCASE, id"), TYPE("Tipo", "category, size DESC, id")
}

class FilesViewModel(private val c: AppContainer) : ViewModel() {
    val items = MutableStateFlow<List<FileItem>?>(null)
    val folders = MutableStateFlow<List<FolderTree.Child>>(emptyList())
    /** Explorador de um aplicativo; nulo nas listas gerais. */
    var app: AppScope? = null
    var search = ""; var ext: String? = null; var flat = false
    val refreshing = MutableStateFlow(false)
    val kept = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    var thumbs = false; private set
    private var page = 60
    private var base: String? = null
    val narrowed get() = app != null || folder != null || category != null || search.isNotEmpty() || ext != null || mode != FileMode.ALL
    val selection = c.files.selection()
    val refused = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    var mode = FileMode.ALL; var category: Category? = null; var sort = SortBy.SIZE; var folder: String? = null
    var oldDays = Limits.OLD_DAYS; private set
    private var usedPct = 0.0
    private var messaging = emptySet<String>()
    /** Itens que o atalho "mais seguros" marcaria. */
    val safest = MutableStateFlow<List<FileItem>>(emptyList())
    private var loading: Job? = null
    private var end = false

    fun reload() { loading?.cancel(); end = false; load(0, maxOf(items.value?.size ?: 0, page)) }
    fun more() { if (!end && loading?.isActive != true) load(items.value?.size ?: 0, page) }

    private fun load(offset: Int, limit: Int) {
        loading = viewModelScope.launch {
            oldDays = c.preferences.settings.first().oldDays
            if (offset == 0) withContext(Dispatchers.IO) {
                usedPct = c.device.read().storageUsedPct
                val all = c.files.candidates()
                messaging = all.filter { it.dupGroup != null && RiskEngine.inMessaging(it.path) }.mapNotNull { it.dupGroup }.toSet()
                safest.value = RiskEngine.safest(all, System.currentTimeMillis())
                c.tuning.get().let { thumbs = it.thumbs; page = it.page }
                app?.let { a ->
                    val node = FolderTree.at(c.appFiles.of(a, c.appFiles.all()), folder)
                    base = node.base; folders.value = if (recursive) emptyList() else node.children
                }
            }
            val (where, args) = where()
            val order = if (mode == FileMode.DUPLICATES) "size DESC, dupGroup, modified, id" else sort.sql
            val page = c.files.page(SimpleSQLiteQuery("SELECT * FROM files WHERE $where ORDER BY $order LIMIT $limit OFFSET $offset", args.toTypedArray()))
            end = page.size < limit
            items.value = if (offset == 0) page else items.value.orEmpty() + page
        }
    }

    /** Com busca ou filtro, a lista desce por todas as subpastas. */
    private val recursive get() = flat || search.isNotEmpty() || ext != null || category != null

    private fun where(withExt: Boolean = true): Pair<String, List<Any>> {
        val args = ArrayList<Any>()
        val sql = StringBuilder("staged = 0 AND ${mode.where}")
        if ('?' in mode.where) args += System.currentTimeMillis() - oldDays * Limits.DAY_MS
        val a = app
        if (a == null) folder?.let { sql.append(" AND location = ?"); args += it }
        else {
            sql.append(" AND ").append(a.where.first); args.addAll(a.where.second)
            if (!recursive) { sql.append(" AND location = ?"); args += base.orEmpty() }
            else folder?.let { sql.append(" AND (location = ? OR location LIKE ? ESCAPE '\\')"); args += it; args += it.like() + AppScope.SEP + "%" }
        }
        category?.let { sql.append(" AND category = '${it.name}'") }
        if (search.isNotEmpty()) { sql.append(" AND name LIKE ? ESCAPE '\\'"); args += "%${search.like()}%" }
        if (withExt) ext?.let { sql.append(" AND name LIKE ? ESCAPE '\\'"); args += "%.${it.like()}" }
        return sql.toString() to args
    }

    /** Extensões presentes na lista atual, das mais comuns para as menos. */
    suspend fun extensions(): List<ExtensionCount> {
        val chosen = ext; ext = ext ?: "" // procura também nas subpastas
        val (where, args) = where(withExt = false); ext = chosen
        return c.files.extensions(SimpleSQLiteQuery("SELECT lower(replace(name, rtrim(name, replace(name, '.', '')), '')) AS ext, COUNT(*) AS count FROM files WHERE $where AND name LIKE '%.%' GROUP BY ext ORDER BY count DESC LIMIT 40", args.toTypedArray()))
            .filter { it.ext.length in 1..10 }
    }

    fun selectAll() = viewModelScope.launch {
        val (where, args) = where()
        kept.tryEmit(c.files.selectAll(c.files.ids(SimpleSQLiteQuery("SELECT id FROM files WHERE $where", args.toTypedArray())))); reload()
    }

    fun gate() = app?.let(c.appFiles::gate)
    fun readApp() = viewModelScope.launch(Dispatchers.IO) {
        refreshing.value = true
        try { c.appFiles.refresh(app ?: return@launch) } finally { refreshing.value = false }
        withContext(Dispatchers.Main) { reload() }
    }

    fun select(item: FileItem, value: Boolean) = viewModelScope.launch {
        val ok = c.files.trySelect(item.id, value)
        if (!ok) refused.tryEmit(Unit)
        items.value = items.value?.map { if (it.id == item.id) it.copy(selected = if (ok) value else item.selected) else it }
    }

    fun assess(f: FileItem) = RiskEngine.assess(f, System.currentTimeMillis(), usedPct, RiskEngine.inMessaging(f.path) || f.dupGroup in messaging)
    fun markSafest() = viewModelScope.launch { c.files.selectOnly(RiskEngine.safest(c.files.candidates(), System.currentTimeMillis()).map { it.id }); reload() }
    fun clearSelection() = viewModelScope.launch { c.files.clearSelection(); reload() }

    /** Selecionados que pedem revisão individual (nota de segurança abaixo de 70). */
    suspend fun delicate(): List<FileItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<FileItem>(); var last = 0L
        while (true) { val page = c.files.selectedAfter(last, 500); if (page.isEmpty()) break; last = page.last().id; page.filterTo(out) { assess(it).safety < 70 } }
        out
    }
    fun selectExtraCopies() = viewModelScope.launch { c.files.selectExtraCopies(); reload() }
}

class FileAdapter(private val grouped: Boolean, private val assess: ((FileItem) -> Assessment)?, private val thumb: ((ImageView, FileItem) -> Boolean)?, private val check: (FileItem, Boolean) -> Unit, private val click: (FileItem) -> Unit) :
    RecyclerView.Adapter<FileAdapter.Holder>() {
    class Holder(val b: ItemFileBinding) : RecyclerView.ViewHolder(b.root)
    private var items: List<FileItem> = emptyList()

    fun submit(new: List<FileItem>) {
        val old = items; items = new
        if (new.size > old.size && old.isNotEmpty() && new[old.lastIndex].id == old.last().id) notifyItemRangeInserted(old.size, new.size - old.size)
        else if (new.size == old.size) new.indices.forEach { if (new[it] != old[it]) notifyItemChanged(it) }
        else notifyDataSetChanged()
    }

    override fun getItemCount() = items.size
    override fun onViewRecycled(h: Holder) { (h.b.icon.tag as? Job)?.cancel() }
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = Holder(ItemFileBinding.inflate(LayoutInflater.from(p.context), p, false)).also { checkByArrows(it.b.row, it.b.check) }
    override fun onBindViewHolder(h: Holder, i: Int) {
        val f = items[i]
        h.b.group.isVisible = grouped && (i == 0 || items[i - 1].dupGroup != f.dupGroup)
        h.b.group.text = "Cópias idênticas de ${f.size.asSize()} cada"
        h.b.icon.isVisible = thumb?.invoke(h.b.icon, f) == true
        h.b.name.text = f.name
        h.b.detail.text = (assess?.invoke(f)?.let { "${it.reason}\n${it.action} · segurança ${it.safety}\n" } ?: "") + "${f.category.label} · ${f.modified.asDate()}\n${f.location}"
        h.b.size.text = f.size.asSize()
        h.b.check.setOnCheckedChangeListener(null)
        h.b.check.isChecked = f.selected
        h.b.check.contentDescription = "Selecionar ${f.name}"
        h.b.check.setOnCheckedChangeListener { _, on -> check(f, on) }
        h.b.row.setOnClickListener { click(f) }
    }
}

fun BaseActivity.showFile(f: FileItem, a: Assessment) {
    val uri = Uri.parse(f.uri)
    val dialog = MaterialAlertDialogBuilder(this).setTitle(f.name)
        .setMessage("Tipo: ${f.category.label}\nTamanho: ${f.size.asSize()}\nData: ${f.modified.asDate()}\nLocal: ${f.location}\n\n${a.reason}. ${a.action}.\n${a.summary}" +
            if (f.category == Category.APK) "\n\nEste arquivo instala um aplicativo. Por segurança, o ClearDroid não o abre." else "")
        .setNegativeButton("Fechar", null)
    if (!isTv) dialog.setNeutralButton("Compartilhar") { _, _ ->
            open(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(contentResolver.getType(uri) ?: "*/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
        }
    if (container.thumbs.available(f)) dialog.setView(ImageView(this).apply {
        adjustViewBounds = true; maxHeight = resources.displayMetrics.heightPixels / 3; setPadding(48, 24, 48, 0); contentDescription = "Prévia de ${f.name}"
        container.thumbs.into(this, f, lifecycleScope, 512)
    })
    if (f.category != Category.APK) dialog.setPositiveButton("Abrir") { _, _ ->
        try { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, contentResolver.getType(uri) ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
        catch (e: ActivityNotFoundException) { toast("Nenhum aplicativo instalado abre este tipo de arquivo.") }
        catch (e: SecurityException) { toast("O arquivo não está mais acessível.") }
    }
    dialog.present()
}

class FilesActivity : BaseActivity() {
    private val vm by model(::FilesViewModel)
    private lateinit var b: ActivityListBinding
    private val pickFolder = registerForActivityResult(PickFolder()) { uri ->
        if (uri == null) return@registerForActivityResult
        if (holdAccess(listOf(uri)) == 0) { toast("O Android não permitiu guardar esse acesso."); return@registerForActivityResult }
        val dirs = container.scanner.dirsOf(uri.authority, DocumentsContract.getTreeDocumentId(uri))
        if (dirs == null || vm.app?.onRoute(dirs) != true) toast("Esta pasta não parece ser deste aplicativo. Ela foi incluída na análise geral.")
        vm.readApp()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityListBinding.inflate(layoutInflater)
        setContentView(b.root)
        vm.mode = FileMode.valueOf(intent.getStringExtra(MODE) ?: FileMode.ALL.name)
        vm.folder = intent.getStringExtra(FOLDER)
        val pkg = intent.getStringExtra(APP); val label = intent.getStringExtra(LABEL).orEmpty()
        vm.app = pkg?.let { AppScope(it, label) }
        if (savedInstanceState == null) vm.category = intent.getStringExtra(CATEGORY)?.let(Category::valueOf)
        b.toolbar.title = vm.folder?.substringAfterLast(" › ") ?: if (pkg != null) label else vm.mode.title
        back(b.toolbar) { finish() }
        menu()
        val adapter = FileAdapter(vm.mode == FileMode.DUPLICATES, null, { v, f -> thumb(vm, v, f) }, { f, on -> vm.select(f, on) }, { showFile(it, vm.assess(it)) })
        val layout = LinearLayoutManager(this)
        b.list.layoutManager = layout; b.list.adapter = ConcatAdapter(folders, adapter); b.list.itemAnimator = null
        b.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) { if (layout.findLastVisibleItemPosition() > adapter.itemCount - 20) vm.more() }
        })
        b.sort.isVisible = vm.mode != FileMode.DUPLICATES
        if (vm.mode == FileMode.DUPLICATES) { b.extra.text = "Marcar cópias extras (mantém a mais antiga)"; b.extra.setOnClickListener { vm.selectExtraCopies() } }
        observe(vm.folders) { folders.submit(it); message() }
        observe(vm.refreshing) { message() }
        observe(vm.kept) { if (it > 0) toast("Uma cópia de cada grupo idêntico ficou desmarcada, para você não perder o conteúdo.") }
        b.filter.setOnClickListener {
            choose("Categoria", listOf("Todas") + Category.entries.map { it.label }, vm.category?.let { it.ordinal + 1 } ?: 0) { vm.category = Category.entries.getOrNull(it - 1); refresh() }
        }
        b.sort.setOnClickListener { choose("Ordenar por", SortBy.entries.map { it.label }, vm.sort.ordinal) { vm.sort = SortBy.entries[it]; refresh() } }
        b.primary.setOnClickListener { startActivity(Intent(this, ConfirmActivity::class.java)) }
        observe(vm.items) { list ->
            if (list == null) return@observe
            adapter.submit(list)
            message()
        }
        observe(vm.selection) {
            b.bottom.isVisible = it.count > 0
            b.total.text = "${plural(it.count, "selecionado", "selecionados")}\n${it.bytes.asSize()}"
        }
        observe(vm.refused) { adapter.notifyDataSetChanged(); toast("Mantenha ao menos uma cópia de cada grupo.") }
        if (vm.app != null && vm.folder == null && savedInstanceState == null) vm.readApp()
    }

    private fun message() {
            val list = vm.items.value ?: return
            b.extra.isVisible = vm.mode == FileMode.DUPLICATES && list.isNotEmpty() || vm.app != null && gateButton()
            b.message.text = if (vm.app != null) appMessage(list.isEmpty()) else if (list.isEmpty()) "Nada encontrado aqui. Se ainda não analisou, ou quer incluir outra pasta, use ${getString(R.string.scan_now)}${if (hasFolderPicker) " ou Configurações › Adicionar pasta" else ""}." else if (vm.mode == FileMode.OLD) "Sem modificação há mais de ${vm.oldDays} dias. ${vm.mode.message}" else vm.folder ?: vm.mode.message
    }

    private fun appMessage(empty: Boolean): String {
        val nothing = empty && vm.folders.value.isEmpty()
        return when {
            vm.refreshing.value -> "Procurando os arquivos deste aplicativo…"
            nothing && (vm.search.isNotEmpty() || vm.ext != null || vm.category != null) -> "Nada encontrado com esse filtro."
            nothing -> "Nenhum arquivo acessível encontrado. O aplicativo pode guardar tudo na área privada, que o Android não abre para outros aplicativos."
            vm.folder != null -> vm.folder!!
            else -> "Só o que o Android deixa ver: pastas compartilhadas do aplicativo e arquivos que ele criou. Não é o total que ele ocupa. As áreas privadas e as pastas Android/data e Android/obb são protegidas."
        }
    }

    /** Oferece o caminho permitido quando parte dos arquivos está fora do alcance. */
    private fun gateButton(): Boolean {
        if (vm.folder != null) return false
        when (vm.gate()) {
            AppFiles.Gate.NEEDS_PERMISSION -> { b.extra.text = "Permitir acesso aos arquivos"; b.extra.setOnClickListener { startActivity(Intent(this, SettingsActivity::class.java)) } }
            AppFiles.Gate.CAN_ADD_FOLDER -> {
                if (!hasFolderPicker) return false
                b.extra.text = "Incluir documentos e outros arquivos"
                b.extra.setOnClickListener {
                    MaterialAlertDialogBuilder(this).setTitle("Autorizar a pasta do aplicativo").setMessage("Fotos, vídeos e áudios já aparecem. Para ver também documentos e mensagens de voz, autorize a pasta que o Android vai mostrar, tocando em “Usar esta pasta”.\n\nSe ela não abrir em Android › media › ${vm.app!!.pkg}, este aplicativo não guarda arquivos compartilhados: volte sem escolher.")
                        .setPositiveButton("Continuar") { _, _ ->
                            runCatching { pickFolder.launch(DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Android/media/${vm.app!!.pkg}")) }.onFailure { toast("Este aparelho não oferece o seletor de pastas.") }
                        }.setNegativeButton("Agora não", null).present()
                }
            }
            else -> return false
        }
        return true
    }

    private fun menu() {
        val m = b.toolbar.menu
        if (vm.mode != FileMode.DUPLICATES) {
            val view = SearchView(b.toolbar.context).apply {
                queryHint = "Nome do arquivo"; maxWidth = Int.MAX_VALUE
                setOnQueryTextListener(object : SearchView.OnQueryTextListener {
                    override fun onQueryTextSubmit(q: String) = false.also { clearFocus() }
                    override fun onQueryTextChange(q: String): Boolean { if (q.trim() != vm.search) { vm.search = q.trim(); vm.reload() }; return true }
                })
            }
            m.add("Buscar").setIcon(R.drawable.ic_search).setActionView(view).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS or MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW)
            m.add("Filtrar por extensão").setOnMenuItemClickListener {
                lifecycleScope.launch {
                    val list = vm.extensions()
                    choose("Extensão", listOf("Todas") + list.map { ".${it.ext} (${it.count})" }, list.indexOfFirst { it.ext == vm.ext } + 1) { vm.ext = list.getOrNull(it - 1)?.ext; refresh() }
                }; true
            }
        }
        if (vm.app != null) m.add("Mostrar tudo sem pastas").setCheckable(true).setOnMenuItemClickListener { vm.flat = !vm.flat; it.isChecked = vm.flat; vm.reload(); true }
        if (vm.mode != FileMode.DUPLICATES) m.add("Selecionar todos desta lista").setOnMenuItemClickListener { if (vm.narrowed) vm.selectAll() else toast("Escolha antes uma categoria, extensão ou busca."); true }
        m.add("Desmarcar todos").setOnMenuItemClickListener { vm.clearSelection(); true }
        if (vm.app != null) m.add("Atualizar").setOnMenuItemClickListener { vm.readApp(); true }
    }

    override fun onStart() { super.onStart(); refresh() }

    private val folders = FolderAdapter { startActivity(Intent(this, FilesActivity::class.java).putExtra(APP, intent.getStringExtra(APP)).putExtra(LABEL, intent.getStringExtra(LABEL)).putExtra(FOLDER, it.location)) }

    private fun refresh() {
        b.filter.text = listOfNotNull(vm.category?.label, vm.ext?.let { ".$it" }).joinToString(" · ").ifEmpty { "Todas as categorias" }
        b.sort.text = vm.sort.label
        vm.reload()
    }

    private fun choose(title: String, options: List<String>, current: Int, pick: (Int) -> Unit) {
        MaterialAlertDialogBuilder(this).setTitle(title).setSingleChoiceItems(options.toTypedArray(), current) { d, i -> d.dismiss(); pick(i) }.present()
    }

    companion object { const val MODE = "mode"; const val FOLDER = "folder"; const val APP = "app"; const val LABEL = "label"; const val CATEGORY = "category" }
}

/** Devolve falso quando não há miniatura para mostrar. */
fun BaseActivity.thumb(vm: FilesViewModel, v: ImageView, f: FileItem): Boolean {
    if (!vm.thumbs || !container.thumbs.available(f)) return false
    v.scaleType = ImageView.ScaleType.CENTER_CROP
    container.thumbs.into(v, f, lifecycleScope, 120)
    return true
}

class FolderAdapter(private val open: (FolderTree.Child) -> Unit) : RecyclerView.Adapter<FileAdapter.Holder>() {
    private var items: List<FolderTree.Child> = emptyList()
    fun submit(new: List<FolderTree.Child>) { if (new != items) { items = new; notifyDataSetChanged() } }
    override fun getItemCount() = items.size
    override fun onCreateViewHolder(p: ViewGroup, t: Int) = FileAdapter.Holder(ItemFileBinding.inflate(LayoutInflater.from(p.context), p, false)).also {
        it.b.group.isVisible = false; it.b.check.isVisible = false; it.b.icon.setImageResource(R.drawable.ic_folder); it.b.row.setPaddingRelative(it.b.row.paddingEnd, it.b.row.paddingTop, it.b.row.paddingEnd, it.b.row.paddingBottom)
    }
    override fun onBindViewHolder(h: FileAdapter.Holder, i: Int) {
        val f = items[i]
        h.b.name.text = f.label; h.b.detail.text = plural(f.count, "arquivo", "arquivos"); h.b.size.text = f.bytes.asSize()
        h.b.row.setOnClickListener { open(f) }
    }
}
