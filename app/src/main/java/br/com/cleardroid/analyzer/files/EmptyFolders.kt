package br.com.cleardroid.analyzer.files

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.domain.usecase.ProtectionPolicy
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.permissions.PermissionManager
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** [uri] nulo: acesso direto ao arquivo (Android 6 a 10). */
data class EmptyFolder(val path: String, val uri: Uri?)

/** Procura e remove pastas vazias. Liberam quase nenhum espaço; servem só para organizar. */
class EmptyFolders(private val context: Context, private val permissions: PermissionManager, private val scanner: FileScanner) {
    suspend fun find(): List<EmptyFolder> {
        val found = ArrayList<EmptyFolder>()
        if (Compat.classicFiles && permissions.fileAccess() == Access.FULL) {
            val pending = ArrayDeque(listOf(File(FileIdentity.primary)))
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val dir = pending.removeFirst()
                val children = dir.listFiles() ?: continue // sem acesso não é o mesmo que vazia
                if (children.isEmpty() && ProtectionPolicy.canRemoveEmptyDir(dir.path)) found += EmptyFolder(dir.path, null)
                children.filterTo(pending) { it.isDirectory }
            }
        }
        for (tree in scanner.userSources().filter { it.pathSegments.firstOrNull() == "tree" }) {
            val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
            while (pending.isNotEmpty()) {
                currentCoroutineContext().ensureActive()
                val id = pending.removeFirst()
                val children = children(tree, id) ?: continue
                val path = FileIdentity.pathFromDocument(tree.authority, id)
                if (children.isEmpty() && path != null && id != DocumentsContract.getTreeDocumentId(tree) && ProtectionPolicy.canRemoveEmptyDir(path))
                    found += EmptyFolder(path, DocumentsContract.buildDocumentUriUsingTree(tree, id))
                children.filter { it.second }.mapTo(pending) { it.first }
            }
        }
        return found.distinctBy { FileIdentity.normalize(it.path) }.sortedBy { it.path }
    }

    /** Confere de novo se cada pasta segue vazia e devolve quantas foram removidas de fato. */
    fun remove(folders: List<EmptyFolder>): Int = folders.count { f ->
        if (!ProtectionPolicy.canRemoveEmptyDir(f.path)) return@count false
        // File.delete recusa pastas com conteúdo; o provedor de documentos não, por isso a nova consulta.
        if (f.uri == null) File(f.path).let { it.isDirectory && it.delete() }
        else children(f.uri, DocumentsContract.getDocumentId(f.uri))?.isEmpty() == true &&
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, f.uri) }.getOrDefault(false)
    }

    /** ID e se é pasta; nulo quando não foi possível ler. */
    private fun children(tree: Uri, id: String): List<Pair<String, Boolean>>? = try {
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_MIME_TYPE), null, null, null)
            ?.use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to (c.getString(1) == Document.MIME_TYPE_DIR)) } }
    } catch (e: Exception) { null }
}
