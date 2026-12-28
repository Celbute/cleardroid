package br.com.cleardroid.analyzer.memory

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Debug
import android.os.Process
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import br.com.cleardroid.data.local.HistoryDao
import br.com.cleardroid.domain.model.Limits
import br.com.cleardroid.domain.model.RamSample
import br.com.cleardroid.domain.usecase.Ram
import java.io.File
import kotlin.math.abs

/** Lê a RAM pelas APIs do Android e guarda um histórico curto. Não mantém nenhum serviço ativo. */
class RamMonitor(private val context: Context, private val history: HistoryDao) {
    private val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager

    /** A partir do Android 14, um aplicativo comum só pode encerrar os próprios processos. */
    val canRequestStop get() = Build.VERSION.SDK_INT < 34

    fun read(): Ram {
        val m = ActivityManager.MemoryInfo().also(manager::getMemoryInfo)
        return Ram(System.currentTimeMillis(), m.totalMem, m.availMem, m.threshold, m.lowMemory, free())
    }

    private fun free(): Long? = runCatching {
        File("/proc/meminfo").useLines { lines -> lines.first { it.startsWith("MemFree:") } }.filter { it.isDigit() }.toLong() * 1024
    }.getOrNull()

    /** Guarda a medição se a anterior tiver ao menos [gap] ms. */
    suspend fun record(r: Ram, gap: Long) {
        if (abs(r.time - (history.lastRam() ?: 0)) < gap) return
        history.addRam(RamSample(r.time, r.total, r.available, r.low))
        history.pruneRam(r.time - 30 * Limits.DAY_MS)
    }

    /** Memória usada pelo próprio ClearDroid; é a única que o Android deixa medir por aplicativo. */
    fun own(): Long? = (manager.getProcessMemoryInfo(intArrayOf(Process.myPid())).firstOrNull()?.totalPss?.takeIf { it > 0 }?.toLong()
        ?: Debug.getPss().takeIf { it > 0 })?.times(1024)

    /** O Android marca como parado o aplicativo que o usuário forçou a parar e ainda não reabriu. */
    fun stopped(pkg: String) = runCatching { context.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_STOPPED != 0 }.getOrDefault(false)

    /** Teclado, tela inicial, telefone, mensagens e acessibilidade nunca são oferecidos para encerramento. */
    fun essential(): Set<String> = buildSet {
        add(context.packageName)
        fun secure(key: String) = Settings.Secure.getString(context.contentResolver, key).orEmpty()
        add(secure(Settings.Secure.DEFAULT_INPUT_METHOD).substringBefore('/'))
        secure(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).split(':').mapTo(this) { it.substringBefore('/') }
        @Suppress("DEPRECATION")
        runCatching { context.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).mapTo(this) { it.activityInfo.packageName } }
        runCatching { add((context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager).defaultDialerPackage) }
        runCatching { add(Telephony.Sms.getDefaultSmsPackage(context)) }
    }

    /**
     * Pede ao Android que encerre os processos em segundo plano. O sistema decide e não informa o resultado;
     * o que está em primeiro plano ou com serviço visível continua ativo.
     */
    fun requestStop(pkg: String): Boolean = canRequestStop && pkg !in essential() && runCatching { manager.killBackgroundProcesses(pkg) }.isSuccess
}
