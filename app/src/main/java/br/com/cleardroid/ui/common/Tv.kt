package br.com.cleardroid.ui.common

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.AdapterView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.graphics.withTranslation
import androidx.core.view.isVisible
import br.com.cleardroid.R
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.ui.ram.RamChart

/** Textos de uma linha, como os botões de diálogo, têm rolagem interna, e o Android não a desconta ao desenhar o primeiro plano. */
private class Ring(private val view: View) : DrawableWrapper(AppCompatResources.getDrawable(view.context, R.drawable.focus_ring)) {
    override fun draw(canvas: Canvas) = canvas.withTranslation(view.scrollX.toFloat(), view.scrollY.toFloat()) { super.draw(this) }
}

/** Contorno no item em foco. Só aparece com controle remoto ou teclado, nunca com toque. */
private class FocusRing : ViewTreeObserver.OnGlobalFocusChangeListener {
    private var view: View? = null
    private var original: Drawable? = null

    override fun onGlobalFocusChanged(old: View?, new: View?) {
        view?.foreground = original
        view = null; original = null
        if (new == null || new.isInTouchMode || new is AdapterView<*> || // listas têm destaque próprio, por item
            !new.isClickable && new !is RamChart) return
        view = new
        // Ao trocar o tema, o Android reaproveita a janela e pode haver dois destaques registrados nela.
        original = new.foreground.takeUnless { it is Ring }
        new.foreground = Ring(new)
    }
}

fun View.showFocus() {
    val ring = FocusRing()
    viewTreeObserver.addOnGlobalFocusChangeListener(ring)
    post { ring.onGlobalFocusChanged(null, findFocus()) } // o foco inicial vem antes do primeiro aviso
}

/** Item com caixa de seleção: a seta para a esquerda leva à caixa, e nela as setas verticais seguem de caixa em caixa. */
fun checkByArrows(row: View, check: View) {
    fun onKey(v: View, act: (View, Int) -> Boolean) = v.setOnKeyListener { view, code, e -> e.action == KeyEvent.ACTION_DOWN && act(view, code) }
    onKey(row) { _, code -> code == KeyEvent.KEYCODE_DPAD_LEFT && check.isVisible && check.requestFocus() }
    onKey(check) { v, code ->
        val direction = when (code) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> return@onKey row.requestFocus()
            KeyEvent.KEYCODE_DPAD_DOWN -> View.FOCUS_DOWN; KeyEvent.KEYCODE_DPAD_UP -> View.FOCUS_UP; else -> return@onKey false
        }
        // A própria linha contém a caixa e não conta como destino.
        val next = row.focusSearch(direction)?.takeIf { it !== row && it !== v }
        (next?.takeIf { it.id == row.id }?.findViewById<View>(check.id)?.takeIf { it.isVisible } ?: next)?.requestFocus(direction) == true
    }
}

/** Mostra o diálogo com o foco visível também na lista e nos botões. */
fun AlertDialog.Builder.present(): AlertDialog = create().apply {
    show()
    window?.decorView?.showFocus()
    listView?.let { it.selector = AppCompatResources.getDrawable(context, R.drawable.focus_ring_list)!!; it.isDrawSelectorOnTop = true }
    // Diálogos só de texto e lista: o foco começa onde a pessoa vai escolher.
    if (!context.isTv) return@apply
    (listView ?: getButton(Dialog.BUTTON_NEGATIVE)?.takeIf { it.visibility == View.VISIBLE } ?: getButton(Dialog.BUTTON_POSITIVE))?.requestFocus()
}

val Context.isTv get() = Compat.isTv(this)

private fun ViewGroup.targets() = getFocusables(View.FOCUS_DOWN).filter { it !== this }
private val View.words get() = (this as? TextView)?.text?.toString()

/**
 * Esvazia a página para montá-la de novo na mesma chamada. Quem usa controle remoto continua no mesmo item;
 * na TV, a primeira montagem já deixa em foco a primeira ação.
 */
fun ViewGroup.redraw() {
    val before = targets(); val focused = findFocus(); val at = before.indexOf(focused); val words = focused?.words
    removeAllViews()
    if (at < 0 && !(context.isTv && rootView.findFocus()?.isClickable != true)) return
    post {
        val now = targets()
        (now.getOrNull(at)?.takeIf { it.words == words } ?: now.firstOrNull { words != null && it.words == words } ?: now.getOrNull(at.coerceIn(0, maxOf(0, now.lastIndex))))?.requestFocus()
    }
}

/** Na TV, o Android costuma trocar telas que não existem por um aviso genérico; aqui isso conta como indisponível. */
fun Context.offers(intent: Intent): Boolean {
    val found = packageManager.resolveActivity(intent, 0)?.activityInfo ?: return false
    return "stub" !in found.packageName.lowercase() && "stub" !in found.name.lowercase()
}
val Context.hasFolderPicker get() = offers(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE))
val Context.hasFilePicker get() = offers(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE))
