package br.com.cleardroid.ui.common

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import br.com.cleardroid.R

/** Barra do armazenamento: cada faixa é proporcional ao espaço ocupado. */
class StorageBar(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private var parts: List<Pair<Int, Float>> = emptyList()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()

    fun show(total: Long, segments: List<Pair<Int, Long>>) {
        parts = segments.map { ContextCompat.getColor(context, it.first) to if (total > 0) it.second.toFloat() / total else 0f }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = h / 3f
        clip.reset(); clip.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.clipPath(clip)
        canvas.drawColor(ContextCompat.getColor(context, R.color.line))
        var x = 0f
        val gap = resources.displayMetrics.density
        for ((color, share) in parts) {
            val w = share * width
            if (w <= 0f) continue
            paint.color = color
            canvas.drawRect(x, 0f, x + maxOf(w - gap, gap), height.toFloat(), paint)
            x += w
        }
    }
}
