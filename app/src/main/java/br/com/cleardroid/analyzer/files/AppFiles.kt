package br.com.cleardroid.analyzer.files

import android.provider.DocumentsContract
import androidx.sqlite.db.SimpleSQLiteQuery
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.data.local.FileDao
import br.com.cleardroid.data.local.OwnedFolder
import br.com.cleardroid.domain.model.FolderTotal
import br.com.cleardroid.domain.usecase.AppScope
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.permissions.PermissionManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Arquivos compartilhados de um aplicativo: os das pastas dele e os que o Android registra como criados por ele. */
class AppFiles(private val files: FileDao, private val scanner: FileScanner, private val permissions: PermissionManager, private val lock: Mutex) {
    enum class Gate { OPEN, NEEDS_PERMISSION, CAN_ADD_FOLDER }

    /** Relê só as pastas do aplicativo e atualiza a lista guardada. */
    suspend fun refresh(app: AppScope) = lock.withLock {
        try {
            files.discardStaged()
            val outcome = scanner.scan(app) {}
            val (where, args) = app.where
            // Se algum local não pôde ser lido, não dá para concluir que o arquivo sumiu.
            val gone = if (outcome.unreadable > 0) emptyList() else files.ids(SimpleSQLiteQuery(
                "SELECT id FROM files WHERE staged = 0 AND $where AND NOT EXISTS (SELECT 1 FROM files n WHERE n.staged = 1 AND n.uri = files.uri AND n.size = files.size AND n.modified = files.modified)", args.toTypedArray()))
            files.mergeStaged(gone)
        } catch (e: Throwable) { withContext(NonCancellable) { files.discardStaged() }; throw e }
    }

    suspend fun all() = files.ownedFolders()
    fun of(app: AppScope, rows: List<OwnedFolder>): List<FolderTotal> = rows.filter { it.owner == app.pkg || app.owns(AppScope.dirs(it.location)) }
        .groupBy { it.location }.map { (l, g) -> FolderTotal(l, g.sumOf { it.count }, g.sumOf { it.bytes }) }

    fun gate(app: AppScope): Gate {
        val access = permissions.fileAccess()
        if (Compat.classicFiles) return if (access == Access.FULL) Gate.OPEN else Gate.NEEDS_PERMISSION
        val media = app.roots.first()
        val covered = scanner.userSources().filter { it.pathSegments.firstOrNull() == "tree" }.any { t ->
            scanner.dirsOf(t.authority, DocumentsContract.getTreeDocumentId(t))?.let { it.size <= media.size && media.subList(0, it.size) == it } == true
        }
        return when { covered -> Gate.OPEN; access == Access.NONE -> Gate.NEEDS_PERMISSION; else -> Gate.CAN_ADD_FOLDER }
    }
}
