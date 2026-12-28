package br.com.cleardroid.compatibility

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Build.VERSION.SDK_INT
import androidx.annotation.ChecksSdkIntAtLeast

/** Centraliza as diferenças entre versões do Android. Detalhes em docs/LIMITACOES_ANDROID.md. */
object Compat {
    /** Android 6 a 10: acesso tradicional aos arquivos do armazenamento compartilhado. */
    val classicFiles get() = SDK_INT <= Build.VERSION_CODES.Q

    /** Android 11+: exclusão de mídia exige confirmação do próprio sistema. */
    val systemDelete @ChecksSdkIntAtLeast(api = 30) get() = SDK_INT >= 30

    /** Android TV, Google TV e aparelhos que se declaram televisão. */
    fun isTv(context: Context) = (context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    val granularMedia @ChecksSdkIntAtLeast(api = 33) get() = SDK_INT >= 33
    val partialMedia @ChecksSdkIntAtLeast(api = 34) get() = SDK_INT >= 34

    /** Android 8+: tamanho real (aplicativo + dados) por API oficial. */
    val appStorageStats @ChecksSdkIntAtLeast(api = 26) get() = SDK_INT >= 26
}
