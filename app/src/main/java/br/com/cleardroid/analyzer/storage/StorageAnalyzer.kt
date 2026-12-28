package br.com.cleardroid.analyzer.storage

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.domain.model.asSize

class StorageAnalyzer(private val context: Context) {
    fun free(): Long = runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }.getOrDefault(0)

    fun total(): Long = runCatching {
        if (Compat.appStorageStats) (context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager).getTotalBytes(StorageManager.UUID_DEFAULT)
        else null
    }.getOrNull() ?: runCatching { StatFs(Environment.getDataDirectory().path).totalBytes }.getOrDefault(0)

    /** Descreve cartões e outros volumes removíveis, inclusive os indisponíveis. */
    fun removable(): List<String> = context.getExternalFilesDirs(null).drop(1).map { dir ->
        runCatching {
            if (dir != null && Environment.getExternalStorageState(dir) == Environment.MEDIA_MOUNTED)
                StatFs(dir.path).let { "${it.availableBytes.asSize()} livres de ${it.totalBytes.asSize()}" }
            else "indisponível no momento"
        }.getOrDefault("indisponível no momento")
    }
}
