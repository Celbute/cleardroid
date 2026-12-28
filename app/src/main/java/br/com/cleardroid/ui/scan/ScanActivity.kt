package br.com.cleardroid.ui.scan

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import br.com.cleardroid.analyzer.ScanState
import br.com.cleardroid.databinding.ActivityScanBinding
import br.com.cleardroid.permissions.Access
import br.com.cleardroid.ui.cleaning.ConfirmActivity
import br.com.cleardroid.ui.common.BaseActivity
import br.com.cleardroid.ui.common.present
import br.com.cleardroid.ui.results.ReportActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ScanActivity : BaseActivity() {
    private lateinit var b: ActivityScanBinding
    private val scans get() = container.scans
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scans.start() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityScanBinding.inflate(layoutInflater)
        setContentView(b.root)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        b.cancel.setOnClickListener { stop() }
        onBackPressedDispatcher.addCallback(this) { stop() }
        if (savedInstanceState == null) { scans.reset(); begin() }
        observe(scans.state, ::render)
    }

    private fun begin() {
        if (scans.state.value is ScanState.Running) return
        if (container.permissions.fileAccess() != Access.NONE) { scans.start(); return }
        b.title.text = "Antes de começar"
        MaterialAlertDialogBuilder(this).setTitle("Acesso aos arquivos")
            .setMessage("Para encontrar arquivos grandes e duplicados, o ClearDroid precisa ler suas fotos, vídeos e áudios. A leitura acontece só neste aparelho e nada é excluído.\n\nVocê pode continuar sem permitir: o restante da análise funciona normalmente.")
            .setCancelable(false)
            .setPositiveButton("Permitir") { _, _ -> ask.launch(container.permissions.filePermissions()) }
            .setNegativeButton("Continuar sem") { _, _ -> scans.start() }.present()
    }

    private fun stop() { if (scans.state.value is ScanState.Running) scans.cancel() else finish() }

    private fun render(s: ScanState) {
        when (s) {
            is ScanState.Running -> {
                b.step.text = "Etapa ${s.progress.step} de 5"
                if (b.title.text != s.progress.title) b.title.text = s.progress.title
                b.detail.text = s.progress.detail
                b.progress.setProgressCompat(s.progress.percent, false)
            }
            is ScanState.Done -> {
                scans.reset()
                startActivity(if (intent.getBooleanExtra(SMART, false)) ConfirmActivity.smart(this) else Intent(this, ReportActivity::class.java).putExtra(ReportActivity.ID, s.scanId))
                finish()
            }
            ScanState.Cancelled -> { scans.reset(); toast("Análise cancelada. Nada foi alterado."); finish() }
            is ScanState.Failed -> { b.title.text = "A análise parou"; b.detail.text = s.message; b.cancel.text = "Voltar" }
            ScanState.Idle -> Unit
        }
    }

    companion object { const val SMART = "smart" }
}
