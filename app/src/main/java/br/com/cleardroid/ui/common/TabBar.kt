package br.com.cleardroid.ui.common

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.*
import android.os.Build
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.graphics.withSave
import br.com.cleardroid.R

enum class Tab(@StringRes val label: Int, @DrawableRes val icon: Int) {
    HOME(R.string.tab_home, R.drawable.tab_home), CLEAN(R.string.tab_clean, R.drawable.tab_clean), FILES(R.string.tab_files, R.drawable.tab_files),
    DEVICE(R.string.tab_device, R.drawable.tab_device), MORE(R.string.tab_more, R.drawable.tab_more)
}

/** Desfoque só no Android 12+ e fora de TVs e aparelhos com pouca memória; nos demais o menu fica opaco. */
private val Context.canBlur get() = Build.VERSION.SDK_INT >= 31 && !isTv && !(getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice

/** Menu flutuante com as abas. A marca da aba atual desliza até a escolhida. */
class TabBar(context: Context, attrs: AttributeSet?) : LinearLayout(context, attrs) {
    var onPick: ((Tab) -> Unit)? = null
    private val dp = resources.displayMetrics.density
    /** Desenha o fundo desfocado; fica por cima da própria sombra, para ela não escurecer o vidro. */
    var behind: ((Canvas) -> Unit)? = null
    private var at = 0f
    private var slide: ValueAnimator? = null
    private fun paint(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = context.getColor(color) }
    private val fill = paint(if (context.canBlur) R.color.glass else R.color.glass_solid)
    private val pill = paint(R.color.glass_pill)
    private val edge = paint(R.color.glass_edge).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * dp }

    init {
        setWillNotDraw(false)
        val pad = (5 * dp).toInt(); setPadding(pad, pad, pad, pad)
        elevation = 8 * dp
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, v.height / 2f) }
        Tab.entries.forEach { t ->
            addView(LinearLayout(context).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER; minimumHeight = (56 * dp).toInt()
                isClickable = true; isFocusable = true
                addView(ImageView(context).apply { setImageResource(t.icon) }, LayoutParams((24 * dp).toInt(), (24 * dp).toInt()))
                addView(TextView(context).apply {
                    setTextAppearance(R.style.Text_Muted); setTextColor(context.getColor(R.color.ink)); setText(t.label)
                    // Cresce com a letra do sistema até o limite que cabe em cinco abas.
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f * resources.configuration.fontScale.coerceIn(1f, 1.15f))
                    maxLines = 1
                }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                setOnClickListener { onPick?.invoke(t) }
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        mark(Tab.HOME)
    }

    fun select(tab: Tab, animate: Boolean) {
        mark(tab); slide?.cancel()
        if (!animate || !isLaidOut) { at = tab.ordinal.toFloat(); invalidate(); return }
        slide = ValueAnimator.ofFloat(at, tab.ordinal.toFloat()).apply { duration = 220; addUpdateListener { at = it.animatedValue as Float; invalidate() }; start() }
    }
    private fun mark(tab: Tab) { for (i in 0 until childCount) getChildAt(i).isSelected = i == tab.ordinal }

    fun focusOn(tab: Tab) = getChildAt(tab.ordinal).requestFocus()

    override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(minOf(MeasureSpec.getSize(w), (480 * dp).toInt()), MeasureSpec.EXACTLY), h)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Brilho em cima e sombra leve embaixo, como a borda de um vidro.
        edge.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), context.getColor(R.color.glass_edge), context.getColor(R.color.glass_edge_low), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        val r = height / 2f; val s = edge.strokeWidth / 2
        behind?.invoke(c)
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, fill)
        val item = (width - paddingLeft - paddingRight) / childCount.toFloat()
        val order = if (layoutDirection == LAYOUT_DIRECTION_RTL) childCount - 1 - at else at
        val x = paddingLeft + item * order; val pr = (height - paddingTop - paddingBottom) / 2f
        c.drawRoundRect(x, paddingTop.toFloat(), x + item, (height - paddingBottom).toFloat(), pr, pr, pill)
        c.drawRoundRect(s, s, width - s, height - s, r, r, edge)
    }
}

/** Páginas com o [TabBar] por cima. Atrás do menu, redesenha o conteúdo da página com desfoque. */
class GlassLayout(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {
    private val glass = if (context.canBlur && Build.VERSION.SDK_INT >= 31) Glass() else null

    override fun drawChild(canvas: Canvas, child: View, time: Long): Boolean {
        if (child is TabBar && Build.VERSION.SDK_INT >= 31 && canvas.isHardwareAccelerated) glass?.record(child) { super.drawChild(it, getChildAt(0), time) }
        return super.drawChild(canvas, child, time)
    }

    @RequiresApi(31)
    private inner class Glass {
        private val node = RenderNode("menu").apply { (18 * resources.displayMetrics.density).let { setRenderEffect(RenderEffect.createBlurEffect(it, it, Shader.TileMode.CLAMP)) } }
        private val shape = Path()

        fun record(bar: TabBar, behind: (Canvas) -> Unit) {
            if (bar.width == 0) return
            node.setPosition(0, 0, bar.width, bar.height)
            val c = node.beginRecording()
            try { c.drawColor(context.getColor(R.color.bg)); c.translate(-bar.left.toFloat(), -bar.top.toFloat()); behind(c) } finally { node.endRecording() }
            val r = bar.height / 2f
            shape.rewind(); shape.addRoundRect(0f, 0f, bar.width.toFloat(), bar.height.toFloat(), r, r, Path.Direction.CW)
            if (bar.behind == null) { bar.behind = { it.withSave { clipPath(shape); drawRenderNode(node) } }; bar.invalidate() }
        }
    }
}
