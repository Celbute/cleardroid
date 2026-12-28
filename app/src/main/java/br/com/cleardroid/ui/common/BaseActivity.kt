package br.com.cleardroid.ui.common

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.ColorRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import br.com.cleardroid.App
import br.com.cleardroid.AppContainer
import br.com.cleardroid.R
import br.com.cleardroid.databinding.ScreenScrollBinding
import br.com.cleardroid.databinding.ViewCardBinding
import br.com.cleardroid.databinding.ViewLinkBinding
import br.com.cleardroid.databinding.ViewRowBinding
import br.com.cleardroid.domain.model.Level
import com.google.android.material.appbar.MaterialToolbar
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

abstract class BaseActivity : AppCompatActivity() {
    val container get() = (application as App).container

    override fun setContentView(view: View?) {
        super.setContentView(view)
        if (view == null) return
        view.showFocus()
        val h = resources.getDimensionPixelSize(R.dimen.edge_h); val e = resources.getDimensionPixelSize(R.dimen.edge_v)
        view.updatePadding(h, e, h, e) // sem barras do sistema, como na TV, o aviso abaixo pode não vir
        // No Android 15 o conteúdo ocupa a tela toda; afasta das barras do sistema.
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(b.left + h, b.top + e, b.right + h, b.bottom + e)
            WindowInsetsCompat.CONSUMED
        }
    }

    /** Monta uma tela rolável com barra de título e devolve a área de conteúdo. */
    protected fun scrollScreen(title: String): LinearLayout {
        val b = ScreenScrollBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.toolbar.title = title
        back(b.toolbar) { onBackPressedDispatcher.onBackPressed() }
        return b.content
    }

    /** Na TV, voltar é o botão do controle; a seta só atrapalharia o caminho do foco. */
    protected fun back(bar: MaterialToolbar, run: () -> Unit) {
        if (!isTv) { bar.setNavigationOnClickListener { run() }; return }
        bar.navigationIcon = null
        // A barra nasce isolada das setas do controle; sem isto, busca e menu ficam fora de alcance.
        bar.touchscreenBlocksFocus = false
        if (android.os.Build.VERSION.SDK_INT >= 26) bar.isKeyboardNavigationCluster = false
    }

    protected fun <T> observe(flow: Flow<T>, block: (T) -> Unit) {
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { block(it) } } }
    }

    fun open(intent: Intent, failure: String = "Este aparelho não oferece essa tela.") {
        try { startActivity(intent) }
        catch (e: android.content.ActivityNotFoundException) { toast(failure) }
        catch (e: SecurityException) { toast(failure) }
    }

    fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}

inline fun <reified T : ViewModel> BaseActivity.model(crossinline create: (AppContainer) -> T): Lazy<T> = lazy(LazyThreadSafetyMode.NONE) {
    ViewModelProvider(this as ComponentActivity, object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST") override fun <V : ViewModel> create(modelClass: Class<V>) = create(container) as V
    })[T::class.java]
}

@get:ColorRes val Level.color get() = when (this) { Level.INFO -> R.color.info; Level.ATTENTION -> R.color.warn; Level.CRITICAL -> R.color.crit }
val Level.badge get() = "$symbol $label"

fun ViewGroup.section(text: String) {
    (LayoutInflater.from(context).inflate(R.layout.view_section, this, false) as TextView).also { it.text = text; addView(it) }
}

fun ViewGroup.row(label: String, value: String) {
    ViewRowBinding.inflate(LayoutInflater.from(context), this, true).also { it.label.text = label; it.value.text = value }
}

fun ViewGroup.note(text: String) {
    TextView(context).also {
        it.setTextAppearance(R.style.Text_Muted); it.text = text
        it.setPadding(0, 0, 0, (12 * resources.displayMetrics.density).toInt()); addView(it)
    }
}

fun ViewGroup.link(text: CharSequence, run: () -> Unit) = ViewLinkBinding.inflate(LayoutInflater.from(context), this, true).root.also { it.text = text; it.setOnClickListener { run() } }

/** Conteúdo de uma aba. [show] é chamado sempre que ela aparece, para mostrar dados atuais. */
abstract class TabPage(protected val a: BaseActivity, protected val page: LinearLayout) { abstract fun show() }

class Action(val label: String, val run: () -> Unit)

fun ViewGroup.card(title: String, body: String, badge: String? = null, @ColorRes badgeColor: Int = R.color.muted, action: Action? = null, second: Action? = null) {
    val b = ViewCardBinding.inflate(LayoutInflater.from(context), this, true)
    b.title.text = title
    b.body.text = body; b.body.isVisible = body.isNotEmpty()
    b.badge.text = badge; b.badge.isVisible = badge != null
    b.badge.setTextColor(ContextCompat.getColor(context, badgeColor))
    b.action.isVisible = action != null; b.action.text = action?.label; b.action.setOnClickListener { action?.run?.invoke() }
    b.action2.isVisible = second != null; b.action2.text = second?.label; b.action2.setOnClickListener { second?.run?.invoke() }
}
