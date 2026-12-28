package br.com.cleardroid.data.local

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import br.com.cleardroid.domain.model.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "scans")
data class ScanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val kind: ScanKind, val score: Int, val json: String,
)

@Entity(tableName = "cleanups")
data class CleanupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val finished: Boolean = false,
    val freeBefore: Long, val freeAfter: Long = 0, val ramBefore: Long, val ramAfter: Long = 0,
    val removed: Int = 0, val failed: Int = 0, val skipped: Int = 0, val bytes: Long = 0,
    val resolved: String = "", val pending: String = "",
    @ColumnInfo(defaultValue = "") val categories: String = "",
    /** De onde veio a maior parte do espaço liberado; vazio em limpezas antigas. */
    @ColumnInfo(defaultValue = "") val origin: String = "", @ColumnInfo(defaultValue = "0") val originBytes: Long = 0,
)

@Entity(tableName = "cleanup_items", indices = [Index("cleanupId")])
data class CleanupItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val cleanupId: Long, val name: String, val size: Long, val status: ItemStatus, val reason: String,
)

@Entity(tableName = "actions")
data class ActionEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val time: Long, val title: String, val result: String)

/** Tamanho das pastas em cada análise completa, para perceber crescimento. */
@Entity(tableName = "folder_sizes", primaryKeys = ["time", "location"])
data class FolderSizeEntity(val time: Long, val location: String, val bytes: Long)

data class OwnedFolder(val location: String, val owner: String?, val count: Int, val bytes: Long)
data class ExtensionCount(val ext: String, val count: Int)
data class CleanStats(val today: Long, val week: Long, val month: Long, val total: Long, val files: Int)

data class CountBytes(val count: Int, val bytes: Long)

@Dao
interface FileDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(items: List<FileItem>)

    @Query("DELETE FROM files WHERE staged = 1") suspend fun discardStaged()
    @Query("DELETE FROM files WHERE staged = 0") suspend fun deleteCurrent()
    @Query("UPDATE files SET staged = 0") suspend fun publish()
    @Transaction suspend fun commitStaged() { deleteCurrent(); publish() }
    @Query("DELETE FROM files") suspend fun clear()

    // Duplicados (sobre a análise em andamento)
    @Query("SELECT size FROM files WHERE staged = 1 AND identity IS NOT NULL AND size BETWEEN :min AND :max GROUP BY size HAVING COUNT(*) > 1 ORDER BY size DESC")
    suspend fun repeatedSizes(min: Long, max: Long): List<Long>
    @Query("SELECT * FROM files WHERE staged = 1 AND identity IS NOT NULL AND size = :size") suspend fun stagedWithSize(size: Long): List<FileItem>
    @Query("UPDATE files SET dupGroup = :group WHERE id IN (:ids)") suspend fun setGroup(ids: List<Long>, group: String)
    @Query("UPDATE files SET dupGroup = NULL WHERE staged = 0 AND dupGroup IN (SELECT dupGroup FROM files WHERE staged = 0 AND dupGroup IS NOT NULL GROUP BY dupGroup HAVING COUNT(*) < 2)")
    suspend fun dissolveSingles()

    // Totais
    @Query("SELECT category, COUNT(*) AS count, SUM(size) AS bytes FROM files WHERE staged = 0 GROUP BY category") suspend fun categories(): List<CategoryTotal>
    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(size),0) AS bytes FROM files WHERE staged = 0 AND size >= :min") suspend fun large(min: Long): CountBytes
    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(size),0) AS bytes FROM files WHERE staged = 0 AND inDownloads = 1 AND modified < :before") suspend fun downloads(before: Long): CountBytes
    @Query("SELECT COUNT(DISTINCT dupGroup) FROM files WHERE staged = 0 AND dupGroup IS NOT NULL") suspend fun dupGroups(): Int
    @Query("SELECT COALESCE(SUM(size * (n - 1)),0) FROM (SELECT size, COUNT(*) AS n FROM files WHERE staged = 0 AND dupGroup IS NOT NULL AND category NOT IN ('APK','TEMP') GROUP BY dupGroup)")
    suspend fun dupWaste(): Long

    // Lista e seleção
    @RawQuery suspend fun page(q: SupportSQLiteQuery): List<FileItem>
    @Query("SELECT * FROM files WHERE id = :id") suspend fun get(id: Long): FileItem?
    @Query("SELECT COUNT(*) AS count, COALESCE(SUM(size),0) AS bytes FROM files WHERE staged = 0 AND selected = 1") fun selection(): Flow<CountBytes>
    @Query("SELECT * FROM files WHERE staged = 0 AND selected = 1 AND id > :after ORDER BY id LIMIT :limit") suspend fun selectedAfter(after: Long, limit: Int): List<FileItem>
    @Query("UPDATE files SET selected = :value WHERE id = :id") suspend fun setSelected(id: Long, value: Boolean)
    @Query("UPDATE files SET selected = 0 WHERE selected = 1") suspend fun clearSelection()
    @Query("SELECT COUNT(*) FROM files WHERE staged = 0 AND dupGroup = :group AND selected = 0 AND id != :id") suspend fun othersKept(group: String, id: Long): Int
    @Query("SELECT * FROM files WHERE staged = 0 AND dupGroup = :group AND selected = 0 LIMIT 20") suspend fun kept(group: String): List<FileItem>
    @Query("DELETE FROM files WHERE id IN (:ids)") suspend fun remove(ids: List<Long>)

    /** Marca as cópias extras de cada grupo, mantendo sempre a mais antiga. Só roda por toque do usuário. */
    @Query("UPDATE files SET selected = 1 WHERE staged = 0 AND dupGroup IS NOT NULL AND EXISTS (SELECT 1 FROM files o WHERE o.staged = 0 AND o.dupGroup = files.dupGroup AND (o.modified < files.modified OR (o.modified = files.modified AND o.id < files.id)))")
    suspend fun markExtras()
    @Query("UPDATE files SET selected = 0 WHERE staged = 0 AND dupGroup IS NOT NULL") suspend fun unmarkDuplicates()
    @Transaction suspend fun selectExtraCopies() { unmarkDuplicates(); markExtras() }

    /** Candidatos ao atalho "mais seguros"; a decisão é do RiskEngine. */
    @Query("SELECT * FROM files WHERE staged = 0 AND (dupGroup IS NOT NULL OR category = 'TEMP')") suspend fun candidates(): List<FileItem>
    @Query("UPDATE files SET selected = 1 WHERE id IN (:ids)") suspend fun mark(ids: List<Long>)
    @Transaction suspend fun selectOnly(ids: List<Long>) { clearSelection(); ids.chunked(500).forEach { mark(it) } }

    @Query("SELECT location, COUNT(*) AS count, SUM(size) AS bytes FROM files WHERE staged = 0 GROUP BY location ORDER BY bytes DESC LIMIT :limit") suspend fun folders(limit: Int): List<FolderTotal>

    @Query("SELECT location, owner, COUNT(*) AS count, SUM(size) AS bytes FROM files WHERE staged = 0 GROUP BY location, owner") suspend fun ownedFolders(): List<OwnedFolder>
    @RawQuery suspend fun folderTotals(q: SupportSQLiteQuery): List<FolderTotal>
    @RawQuery suspend fun extensions(q: SupportSQLiteQuery): List<ExtensionCount>
    @RawQuery suspend fun ids(q: SupportSQLiteQuery): List<Long>

    /** Desfaz a marcação de uma cópia em cada grupo que ficaria sem nenhuma. Devolve quantas foram mantidas. */
    @Query("UPDATE files SET selected = 0 WHERE id IN (SELECT MIN(id) FROM files WHERE staged = 0 AND dupGroup IS NOT NULL GROUP BY dupGroup HAVING SUM(selected) = COUNT(*))")
    suspend fun keepOnePerGroup(): Int
    @Transaction suspend fun selectAll(ids: List<Long>): Int { ids.chunked(500).forEach { mark(it) }; return keepOnePerGroup() }

    // Releitura das pastas de um só aplicativo: conserva seleção e grupos do que não mudou.
    @Query("UPDATE files SET owner = (SELECT n.owner FROM files n WHERE n.staged = 1 AND n.uri = files.uri) WHERE staged = 0 AND owner IS NULL AND EXISTS (SELECT 1 FROM files n WHERE n.staged = 1 AND n.uri = files.uri AND n.owner IS NOT NULL)")
    suspend fun adoptOwners()
    @Query("UPDATE OR IGNORE files SET staged = 0 WHERE staged = 1") suspend fun publishNew()
    @Transaction suspend fun mergeStaged(gone: List<Long>) { gone.chunked(500).forEach { remove(it) }; adoptOwners(); publishNew(); discardStaged(); dissolveSingles() }

    /** Retorna falso quando a seleção deixaria um grupo de duplicados sem nenhuma cópia. */
    @Transaction suspend fun trySelect(id: Long, value: Boolean): Boolean {
        val item = get(id) ?: return false
        if (value && item.dupGroup != null && othersKept(item.dupGroup, id) == 0) return false
        setSelected(id, value)
        return true
    }
}

@Dao
interface HistoryDao {
    @Insert suspend fun addScan(s: ScanEntity): Long
    @Query("SELECT * FROM scans WHERE id = :id") suspend fun scan(id: Long): ScanEntity?
    @Query("SELECT * FROM scans WHERE kind != 'SCHEDULED' ORDER BY id DESC LIMIT 1") fun latest(): Flow<ScanEntity?>
    @Query("SELECT * FROM scans WHERE kind != 'SCHEDULED' ORDER BY id DESC LIMIT 1") suspend fun latestOnce(): ScanEntity?
    @Query("SELECT * FROM scans ORDER BY id DESC LIMIT 50") fun scans(): Flow<List<ScanEntity>>
    @Insert suspend fun addCleanup(c: CleanupEntity): Long
    @Update suspend fun updateCleanup(c: CleanupEntity)
    @Query("SELECT * FROM cleanups WHERE id = :id") suspend fun cleanup(id: Long): CleanupEntity?
    @Query("SELECT * FROM cleanups ORDER BY id DESC LIMIT 50") fun cleanups(): Flow<List<CleanupEntity>>
    @Insert suspend fun addItems(items: List<CleanupItemEntity>)
    @Query("SELECT * FROM cleanup_items WHERE cleanupId = :id ORDER BY status, id LIMIT :limit") suspend fun items(id: Long, limit: Int): List<CleanupItemEntity>
    @Insert suspend fun addAction(a: ActionEntity)
    @Query("SELECT * FROM actions ORDER BY id DESC LIMIT 50") fun actions(): Flow<List<ActionEntity>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addFolders(f: List<FolderSizeEntity>)
    @Query("SELECT MIN(time) FROM folder_sizes WHERE time BETWEEN :from AND :to") suspend fun folderBaseline(from: Long, to: Long): Long?
    @Query("SELECT * FROM folder_sizes WHERE time = :time") suspend fun foldersAt(time: Long): List<FolderSizeEntity>
    @Query("DELETE FROM folder_sizes WHERE time < :before") suspend fun pruneFolders(before: Long)
    @Query("DELETE FROM folder_sizes") suspend fun clearFolders()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun addRam(s: RamSample)
    @Query("SELECT MAX(time) FROM ram_samples") suspend fun lastRam(): Long?
    @Query("SELECT * FROM ram_samples WHERE time >= :from ORDER BY time") suspend fun ramSince(from: Long): List<RamSample>
    @Query("DELETE FROM ram_samples WHERE time < :before") suspend fun pruneRam(before: Long)
    @Query("DELETE FROM ram_samples") suspend fun clearRam()
    /** Nomes de arquivos excluídos não precisam ficar guardados para sempre. */
    @Query("DELETE FROM cleanup_items WHERE cleanupId IN (SELECT id FROM cleanups WHERE time < :before)") suspend fun pruneItems(before: Long)
    @Query("SELECT COALESCE(SUM(CASE WHEN time >= :today THEN bytes END),0) AS today, COALESCE(SUM(CASE WHEN time >= :week THEN bytes END),0) AS week, COALESCE(SUM(CASE WHEN time >= :month THEN bytes END),0) AS month, COALESCE(SUM(bytes),0) AS total, COALESCE(SUM(removed),0) AS files FROM cleanups")
    fun stats(today: Long, week: Long, month: Long): Flow<CleanStats>
    @Query("DELETE FROM scans") suspend fun clearScans()
    @Query("DELETE FROM cleanups") suspend fun clearCleanups()
    @Query("DELETE FROM cleanup_items") suspend fun clearItems()
    @Query("DELETE FROM actions") suspend fun clearActions()
    @Transaction suspend fun clearAll() { clearScans(); clearCleanups(); clearItems(); clearActions(); clearFolders(); clearRam() }
}

@Database(entities = [FileItem::class, ScanEntity::class, CleanupEntity::class, CleanupItemEntity::class, ActionEntity::class, FolderSizeEntity::class, RamSample::class], version = 4)
abstract class AppDatabase : RoomDatabase() {
    abstract fun files(): FileDao
    abstract fun history(): HistoryDao

    companion object {
        val V1_TO_V2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) =
                db.execSQL("CREATE TABLE IF NOT EXISTS `folder_sizes` (`time` INTEGER NOT NULL, `location` TEXT NOT NULL, `bytes` INTEGER NOT NULL, PRIMARY KEY(`time`, `location`))")
        }
        val V2_TO_V3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `ram_samples` (`time` INTEGER NOT NULL, `total` INTEGER NOT NULL, `available` INTEGER NOT NULL, `low` INTEGER NOT NULL, PRIMARY KEY(`time`))")
                db.execSQL("ALTER TABLE `files` ADD COLUMN `owner` TEXT")
                db.execSQL("ALTER TABLE `cleanups` ADD COLUMN `categories` TEXT NOT NULL DEFAULT ''")
            }
        }
        val V3_TO_V4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cleanups` ADD COLUMN `origin` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `cleanups` ADD COLUMN `originBytes` INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
