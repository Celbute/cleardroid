package br.com.cleardroid.analyzer.files

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.MediaStore
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.data.TuningSource
import br.com.cleardroid.data.local.FileDao
import br.com.cleardroid.domain.model.*
import br.com.cleardroid.domain.usecase.AppScope
import br.com.cleardroid.domain.usecase.FileClassifier
import br.com.cleardroid.domain.usecase.ProtectionPolicy
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.permissions.PermissionManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Percorre as áreas autorizadas em lotes, somente leitura. Grava apenas o índice local. */
class FileScanner(private val context: Context, private val dao: FileDao, private val permissions: PermissionManager, private val tuning: TuningSource) {
    data class Outcome(val count: Int, val unreadable: Int)

    private val resolver get() = context.contentResolver
    private var count = 0
    private var unreadable = 0
    private var batchSize = 200
    /** Quando presente, a leitura se limita às pastas desse aplicativo. */
    private var app: AppScope? = null

    fun userSources(): List<Uri> = resolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri }

    fun hasAnySource() = permissions.fileAccess() != Access.NONE || userSources().isNotEmpty()

    /** Quem chama deve segurar a trava do índice. */
    suspend fun scan(only: AppScope? = null, onProgress: (Int) -> Unit): Outcome {
        count = 0; unreadable = 0; app = only; batchSize = tuning.get().batch
        // A primeira fonte a registrar um arquivo prevalece. No Android 11+, a MediaStore vem antes porque
        // sua exclusão passa pela confirmação do sistema; nos antigos, a pasta escolhida alcança também o cartão SD.
        if (Compat.systemDelete) { media(onProgress); documents(onProgress) } else { documents(onProgress); media(onProgress) }
        return Outcome(count, unreadable)
    }

    private suspend fun media(onProgress: (Int) -> Unit) {
        if (permissions.fileAccess() == Access.NONE) return
        if (Compat.classicFiles) collection(MediaStore.Files.getContentUri("external"), null, onProgress)
        else {
            collection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*", onProgress)
            collection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*", onProgress)
            collection(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/*", onProgress)
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun collection(base: Uri, defaultMime: String?, onProgress: (Int) -> Unit) {
        val scope = app ?: return read(base, defaultMime, "", null, onProgress)
        // Filtro amplo no banco do Android; o exato é feito linha a linha.
        val places = scope.roots.filter { it.size != 2 }.map { "%/" + it.joinToString("/") + "/%" }
        read(base, defaultMime, places.joinToString(" OR ", " AND (", ")") { "${MediaStore.MediaColumns.DATA} LIKE ?" }, places, onProgress)
        // Em separado: ao ver o dono no filtro, o Android 14+ descarta arquivos cujo dono não é visível para este aplicativo.
        if (OWNER) read(base, defaultMime, " AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME} = ?", listOf(scope.pkg), onProgress)
    }

    @Suppress("DEPRECATION") // DATA é usado apenas para exibir o local e identificar o arquivo.
    private suspend fun read(base: Uri, defaultMime: String?, only: String, args: List<String>?, onProgress: (Int) -> Unit) {
        val c = MediaStore.MediaColumns._ID
        val projection = arrayOf(c, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED, MediaStore.MediaColumns.MIME_TYPE) + if (OWNER) arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME) else emptyArray()
        val scope = app
        val cursor = try { resolver.query(base, projection, "${MediaStore.MediaColumns.SIZE} > 0$only", args?.toTypedArray(), null) }
        catch (e: SecurityException) { null } catch (e: IllegalArgumentException) { null }
        if (cursor == null) { unreadable++; return }
        val batch = ArrayList<FileItem>(batchSize)
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                val path = it.getString(2)
                val name = it.getString(1) ?: path?.substringAfterLast('/') ?: continue
                if (ProtectionPolicy.isProtected(path, name)) continue
                if (Compat.classicFiles && (path == null || !File(path).isFile)) continue // pastas e registros desatualizados
                val owner = if (OWNER) it.getString(6) else null
                if (scope != null && owner != scope.pkg && !scope.owns(AppScope.dirs(display(path)))) continue
                val mime = it.getString(5) ?: defaultMime
                batch += FileItem(uri = ContentUris.withAppendedId(base, it.getLong(0)).toString(), source = Source.MEDIASTORE, name = name,
                    location = display(path), path = path, identity = path?.let(FileIdentity::normalize), size = it.getLong(3),
                    modified = it.getLong(4) * 1000, category = FileClassifier.classify(name, mime), inDownloads = FileIdentity.isDownloads(path), owner = owner)
                if (batch.size >= batchSize) flush(batch, onProgress)
            }
        }
        flush(batch, onProgress)
    }

    private suspend fun documents(onProgress: (Int) -> Unit) {
        val (trees, single) = userSources().partition { it.pathSegments.firstOrNull() == "tree" }
        val batch = ArrayList<FileItem>(batchSize)
        for (tree in trees) {
            val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val dir = pending.removeFirst()
                val scope = app
                val dirs = if (scope == null) null else dirsOf(tree.authority, dir) ?: continue
                if (scope != null && !scope.onRoute(dirs!!)) continue
                val mine = scope == null || scope.owns(dirs!!)
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir)
                query(children) { id, name, mime, size, modified ->
                    if (mime == Document.MIME_TYPE_DIR) pending += id
                    else if (mine) document(DocumentsContract.buildDocumentUriUsingTree(tree, id), id, name, mime, size, modified)?.let(batch::add)
                }
                if (batch.size >= batchSize) flush(batch, onProgress)
            }
        }
        if (app == null) for (uri in single) {
            currentCoroutineContext().ensureActive()
            query(uri) { id, name, mime, size, modified -> document(uri, id, name, mime, size, modified)?.let(batch::add) }
        }
        flush(batch, onProgress)
    }

    private fun document(uri: Uri, id: String, name: String, mime: String?, size: Long, modified: Long): FileItem? {
        val path = FileIdentity.pathFromDocument(uri.authority, id)
        if (size <= 0 || ProtectionPolicy.isProtected(path, name)) return null
        val downloads = uri.authority == "com.android.providers.downloads.documents" || FileIdentity.isDownloads(path)
        return FileItem(uri = uri.toString(), source = Source.SAF, name = name, location = if (path != null) display(path) else if (downloads) "Downloads" else "Escolhido por você",
            path = path, identity = path?.let(FileIdentity::normalize), size = size, modified = modified,
            category = FileClassifier.classify(name, mime), inDownloads = downloads)
    }

    private inline fun query(uri: Uri, row: (String, String, String?, Long, Long) -> Unit) {
        val projection = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED)
        // Provedores externos podem lançar exceções variadas; a pasta é contada como inacessível.
        val cursor = try { resolver.query(uri, projection, null, null, null) } catch (e: Exception) { null }
        if (cursor == null) { unreadable++; return }
        cursor.use { while (it.moveToNext()) row(it.getString(0) ?: continue, it.getString(1) ?: continue, it.getString(2), it.getLong(3), it.getLong(4)) }
    }

    private suspend fun flush(batch: MutableList<FileItem>, onProgress: (Int) -> Unit) {
        if (batch.isEmpty()) return
        dao.insert(batch.toList())
        count += batch.size
        batch.clear()
        onProgress(count)
    }

    /** Pastas do documento, relativas ao volume e em minúsculas. */
    fun dirsOf(authority: String?, docId: String): List<String>? = FileIdentity.pathFromDocument(authority, docId)?.let { AppScope.dirs(display(it.trimEnd('/') + "/x")) }

    private fun display(path: String?): String {
        val dir = path?.substringBeforeLast('/', "") ?: return "Local não informado"
        return if (FileIdentity.normalize(dir).startsWith(FileIdentity.primary)) "Interno" + FileIdentity.trimRoot(dir).replace("/", " › ")
        else "Cartão ou outro volume › " + dir.split('/').drop(3).joinToString(" › ")
    }

    private companion object { val OWNER = android.os.Build.VERSION.SDK_INT >= 29 }
}
