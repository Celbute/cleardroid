package br.com.cleardroid.analyzer.memory

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import br.com.cleardroid.analyzer.storage.StorageAnalyzer
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.domain.model.Cpu
import br.com.cleardroid.domain.model.DeviceInfo
import br.com.cleardroid.domain.model.Limits
import kotlinx.coroutines.delay
import java.io.File

class DeviceAnalyzer(private val context: Context, private val storage: StorageAnalyzer) {
    fun read(): DeviceInfo {
        val mem = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mem)
        return DeviceInfo(
            Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL, Build.VERSION.RELEASE, Build.VERSION.SDK_INT,
            Build.SUPPORTED_ABIS.firstOrNull() ?: "desconhecida", mem.totalMem, mem.availMem, mem.lowMemory,
            storage.total(), storage.free(), storage.removable(),
            (SystemClock.elapsedRealtime() / Limits.DAY_MS).toInt(),
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode && hasBattery(),
            batteryTemp(), if (Build.VERSION.SDK_INT >= 29) (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus else null,
        )
    }

    /** TVs e aparelhos ligados na tomada podem informar uma bateria que não existe. */
    fun hasBattery() = !Compat.isTv(context) && battery()?.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true) != false
    private fun battery() = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    private fun batteryTemp(): Double? = battery()?.takeIf { hasBattery() }
        ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { it / 10.0 }

    /**
     * Uso do processador inteiro em 10 amostras de meio segundo. Só funciona até o Android 7:
     * depois disso o sistema bloqueia a leitura para aplicativos comuns, e o resultado é nulo.
     */
    suspend fun cpu(): Cpu? {
        val samples = ArrayList<Int>()
        var last = cpuTicks() ?: return null
        repeat(10) {
            delay(500)
            val now = cpuTicks() ?: return null
            val total = now.first - last.first
            if (total > 0) samples += (100 * (total - (now.second - last.second)) / total).toInt().coerceIn(0, 100)
            last = now
        }
        return if (samples.isEmpty()) null else Cpu(samples.average().toInt(), samples.max(), samples.count { it >= 80 } >= samples.size * 0.8)
    }

    /** Total e ociosos, em ciclos. */
    private fun cpuTicks(): Pair<Long, Long>? = runCatching {
        val v = File("/proc/stat").useLines { it.first() }.split(Regex(" +")).drop(1).take(8).map { it.toLong() }
        (v.sum() to v[3] + v[4]).takeIf { v.sum() > 0 }
    }.getOrNull()
}
