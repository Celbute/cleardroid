package br.com.cleardroid.ui.common

import android.graphics.Rect
import android.widget.LinearLayout
import androidx.lifecycle.lifecycleScope
import br.com.cleardroid.R
import br.com.cleardroid.databinding.ViewTipBinding
import br.com.cleardroid.domain.usecase.Tip
import kotlinx.coroutines.launch

/** Dica no meio do conteúdo, sem janela nem aviso. O X a dispensa de vez; todas podem ser desligadas em Configurações. */
suspend fun BaseActivity.tip(page: LinearLayout, tip: Tip?, reveal: Boolean = false): Boolean {
    if (tip == null || !container.preferences.showsTip(tip.id)) return false
    val b = ViewTipBinding.inflate(layoutInflater, page, true)
    b.gain.text = tip.gain; b.advice.text = tip.advice
    // Na TV as setas pulariam o X, que fica no canto; a linha inteira recebe o foco e OK dispensa.
    val target = if (isTv) b.root.apply { b.dismiss.isFocusable = false; setPadding(resources.getDimensionPixelSize(R.dimen.focus_pad), 0, 0, 0) } else b.dismiss
    target.setOnClickListener { page.removeView(b.root); lifecycleScope.launch { container.preferences.hideTip(tip.id) } }
    // Rola só o necessário para a dica não ficar atrás do menu flutuante.
    if (reveal) b.root.post { b.root.requestRectangleOnScreen(Rect(0, 0, b.root.width, b.root.height + resources.getDimensionPixelSize(R.dimen.page_end))) }
    return true
}
