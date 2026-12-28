package br.com.cleardroid.data

import android.content.Context
import br.com.cleardroid.domain.model.Limits
import java.io.File

/** Cache e temporários do próprio ClearDroid: a única limpeza que não passa por arquivos do usuário. */
class OwnCache(private val context: Context) {
    private fun files() = listOfNotNull(context.cacheDir, context.externalCacheDir).flatMap { d -> d.walkBottomUp().filter { it != d } }
    fun size() = files().filter { it.isFile }.sumOf { it.length() }
    /** Devolve os bytes realmente liberados. */
    fun clear(): Long { val before = size(); files().forEach(File::delete); return before - size() }
    /** Retenção: descarta o que passou de 7 dias. */
    fun expire(now: Long) = files().filter { it.isFile && now - it.lastModified() > 7 * Limits.DAY_MS }.forEach { it.delete() }
}
