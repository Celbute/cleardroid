package br.com.cleardroid.cleaner

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.domain.model.FileItem
import br.com.cleardroid.domain.model.Source
import java.io.File
import java.io.FileNotFoundException

class AndroidDeletionGateway(private val context: Context, private val consent: suspend (IntentSender) -> Boolean) : DeletionGateway {
    private val resolver get() = context.contentResolver

    override suspend fun probe(item: FileItem): Probe {
        if (item.source == Source.MEDIASTORE && Compat.classicFiles) {
            val f = File(item.path ?: return Probe.Inaccessible)
            return when { f.isFile -> Probe.Exists(f.length()); f.parentFile?.canRead() == true -> Probe.Missing; else -> Probe.Inaccessible }
        }
        val column = if (item.source == Source.SAF) DocumentsContract.Document.COLUMN_SIZE else MediaStore.MediaColumns.SIZE
        return try {
            val c = resolver.query(Uri.parse(item.uri), arrayOf(column), null, null, null) ?: return Probe.Inaccessible
            c.use { if (it.moveToFirst()) Probe.Exists(it.getLong(0)) else Probe.Missing }
        } catch (e: SecurityException) { Probe.Inaccessible }
        catch (e: Exception) {
            // Provedores informam arquivo ausente envolvendo FileNotFoundException em outra exceção.
            if (generateSequence<Throwable>(e) { it.cause }.any { it is FileNotFoundException || "FileNotFound" in it.message.orEmpty() || "Missing file" in it.message.orEmpty() }) Probe.Missing
            else Probe.Inaccessible
        }
    }

    override fun needsConsent(item: FileItem) = item.source == Source.MEDIASTORE && Compat.systemDelete

    override suspend fun requestConsent(items: List<FileItem>): Boolean {
        if (!Compat.systemDelete) return false
        return items.chunked(500).map { part ->
            runCatching { MediaStore.createDeleteRequest(resolver, part.map { Uri.parse(it.uri) }).intentSender }.getOrNull()?.let { consent(it) } ?: false
        }.all { it }
    }

    override suspend fun delete(item: FileItem): String? = try {
        val uri = Uri.parse(item.uri)
        if (item.source == Source.SAF) {
            if (DocumentsContract.deleteDocument(resolver, uri)) null else "O local não permitiu excluir este arquivo."
        } else {
            // Android 6 a 10: remove o arquivo e só então o registro na biblioteca de mídia.
            val f = File(item.path!!)
            if (f.delete() || !f.exists()) { resolver.delete(uri, null, null); null }
            else if (item.path.startsWith("/storage/emulated/")) "O arquivo está em uso ou protegido."
            else "O Android não permite excluir direto do cartão. Escolha a pasta do cartão em Configurações e analise de novo."
        }
    } catch (e: SecurityException) { "O Android não deu permissão para excluir este arquivo." }
    catch (e: FileNotFoundException) { null }
    catch (e: Exception) { "O local não permite excluir por aqui. Use o gerenciador de arquivos do aparelho." }
}
