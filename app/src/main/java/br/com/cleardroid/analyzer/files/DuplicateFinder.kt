package br.com.cleardroid.analyzer.files

import br.com.cleardroid.domain.model.FileItem
import br.com.cleardroid.domain.model.Source
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.math.abs

/** Confirma duplicados pelo conteúdo: primeiro um trecho inicial, depois SHA-256 do arquivo inteiro. */
class DuplicateFinder(private val open: (FileItem) -> InputStream?) {
    /** Recebe arquivos de mesmo tamanho; devolve apenas grupos com conteúdo idêntico. */
    suspend fun group(sameSize: List<FileItem>): Map<String, List<FileItem>> {
        val distinct = sameSize.filter { it.identity != null }.distinctBy { it.identity }.let { all ->
            // Mesmo nome e data vindos de APIs diferentes pode ser um só arquivo com dois caminhos: na dúvida, ignora.
            all.filterNot { a -> a.source == Source.SAF && all.any { b -> b.source == Source.MEDIASTORE && b.name == a.name && abs(b.modified - a.modified) < 2000 } }
        }
        return distinct.groupBy { hash(it, HEAD) }.filter { it.key != null && it.value.size > 1 }.values
            .flatMap { candidates -> candidates.map { hash(it, Long.MAX_VALUE) to it } }
            .groupBy({ it.first }, { it.second })
            .filter { it.key != null && it.value.size > 1 }
            .mapKeys { it.key!! }
    }

    private suspend fun hash(item: FileItem, limit: Long): String? = try {
        open(item)?.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var read = 0L
            while (read < limit) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer, 0, minOf(buffer.size.toLong(), limit - read).toInt())
                if (n < 0) break
                digest.update(buffer, 0, n); read += n
            }
            // Conteúdo menor que o esperado: arquivo mudou durante a leitura, não dá para confirmar.
            if (read < minOf(limit, item.size)) null else digest.digest().joinToString("") { "%02x".format(it) }
        }
    } catch (e: IOException) { null } catch (e: SecurityException) { null } catch (e: IllegalArgumentException) { null }

    private companion object { const val HEAD = 64 * 1024L }
}
