package br.com.cleardroid.ui.files

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import br.com.cleardroid.domain.model.Category
import br.com.cleardroid.domain.model.FileItem
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Miniaturas só do que está na tela, duas por vez, com cache de 4 MB. */
class Thumbs(private val context: Context) {
    private val cache = object : LruCache<String, Bitmap>(4_000_000) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val gate = Semaphore(2)

    fun clear() = cache.evictAll()
    fun available(f: FileItem) = f.category == Category.IMAGE || f.category == Category.VIDEO

    fun into(view: ImageView, f: FileItem, scope: CoroutineScope, px: Int) {
        (view.tag as? Job)?.cancel()
        val key = "${f.uri}|${f.modified}|$px"
        val ready = cache.get(key)
        view.setImageBitmap(ready)
        if (ready == null) view.tag = scope.launch {
            val b = gate.withPermit { withContext(Dispatchers.IO) { load(f, px) } } ?: return@launch
            cache.put(key, b); view.setImageBitmap(b)
        }
    }

    private fun load(f: FileItem, px: Int): Bitmap? = try {
        val uri = Uri.parse(f.uri)
        if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri, Size(px, px), null)
        else if (f.category == Category.IMAGE) {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) o.inSampleSize *= 2
            o.inJustDecodeBounds = false
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        } else f.path?.let { @Suppress("DEPRECATION") ThumbnailUtils.createVideoThumbnail(it, MediaStore.Video.Thumbnails.MINI_KIND) }?.let {
            val scale = px.toFloat() / maxOf(it.width, it.height)
            if (scale < 1) Bitmap.createScaledBitmap(it, maxOf(1, (it.width * scale).toInt()), maxOf(1, (it.height * scale).toInt()), true) else it
        }
    } catch (e: Exception) { null } catch (e: OutOfMemoryError) { cache.evictAll(); null }
}
