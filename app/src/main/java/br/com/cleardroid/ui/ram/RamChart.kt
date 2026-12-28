package br.com.cleardroid.ui.ram

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.TypedValue
import android.graphics.Rect
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import br.com.cleardroid.R
import kotlin.math.abs

/** Linha do uso da RAM, de 0 a 100%. Intervalos sem medição ficam em branco, sem preencher valores. */
class RamChart(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    class Point(val time: Long, val pct: Float)
    var onPick: ((Point?) -> Unit)? = null
    private var points: List<Point> = emptyList()
    private var from = 0L; private var to = 1L; private var gap = Long.MAX_VALUE
    private var start = ""; private var end = ""
    private var picked: Point? = null
    private val dp = resources.displayMetrics.density
    private fun color(id: Int) = ContextCompat.getColor(context, id)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(R.color.brand); strokeWidth = 2 * dp; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(R.color.brand) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(R.color.bg) }
    private val grid = Paint().apply { color = color(R.color.line); strokeWidth = dp }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = color(R.color.muted); textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics) }
    /** Folga para o contorno de foco, que só existe na TV. */
    private val pad = resources.getDimension(R.dimen.focus_pad)
    private val left get() = pad + text.measureText("100%") + 8 * dp
    private val bottom get() = height - pad - text.textSize - 8 * dp
    private val top get() = pad + text.textSize

    /** [gap]: maior distância entre medições que ainda pode ser ligada por uma linha. */
    fun show(points: List<Point>, from: Long, to: Long, gap: Long, start: String, end: String) {
        this.points = points; this.from = from; this.to = maxOf(to, from + 1); this.gap = gap; this.start = start; this.end = end
        picked = null; invalidate()
    }

    private fun x(t: Long) = left + (width - pad - left - 6 * dp) * ((t - from).toFloat() / (to - from))
    private fun y(p: Float) = bottom - (bottom - top) * p / 100

    override fun onDraw(c: Canvas) {
        for (v in listOf(0, 50, 100)) { c.drawLine(left, y(v.toFloat()), width - pad, y(v.toFloat()), grid); c.drawText("$v%", pad, y(v.toFloat()) + text.textSize / 3, text) }
        c.drawText(start, left, height - pad - 2 * dp, text); c.drawText(end, width - pad - text.measureText(end), height - pad - 2 * dp, text)
        val path = Path()
        points.forEachIndexed { i, p ->
            val joined = i > 0 && p.time - points[i - 1].time <= gap
            val next = i < points.lastIndex && points[i + 1].time - p.time <= gap
            if (joined) path.lineTo(x(p.time), y(p.pct)) else path.moveTo(x(p.time), y(p.pct))
            if (!joined && !next) c.drawCircle(x(p.time), y(p.pct), 4 * dp, dot)
        }
        c.drawPath(path, line)
        (picked ?: points.lastOrNull())?.let {
            if (picked != null) c.drawLine(x(it.time), top, x(it.time), bottom, text)
            c.drawCircle(x(it.time), y(it.pct), 6 * dp, ring); c.drawCircle(x(it.time), y(it.pct), 4 * dp, dot)
        }
    }

    init { isFocusable = true }

    /** Com o controle remoto, as setas percorrem as medições; na ponta, o foco segue adiante. */
    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        val step = when (code) { KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1; else -> 0 }
        if (step == 0 || points.isEmpty()) return super.onKeyDown(code, e)
        val i = picked?.let { points.indexOf(it) + step } ?: points.lastIndex
        if (i !in points.indices) return super.onKeyDown(code, e)
        picked = points[i]; onPick?.invoke(picked); invalidate()
        return true
    }

    override fun onFocusChanged(gain: Boolean, direction: Int, from: Rect?) {
        super.onFocusChanged(gain, direction, from)
        if (!gain && picked != null) { picked = null; onPick?.invoke(null) }
        invalidate()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility") // o resumo em texto traz os mesmos dados ao leitor de tela
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (points.isEmpty()) return false
        when (e.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { picked = points.minBy { abs(x(it.time) - e.x) }; onPick?.invoke(picked) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { picked = null; onPick?.invoke(null) }
        }
        invalidate()
        return true
    }
}
