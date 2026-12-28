package br.com.cleardroid.data

import android.app.ActivityManager
import android.content.Context
import br.com.cleardroid.data.preferences.Preferences
import br.com.cleardroid.domain.model.Tuning
import kotlinx.coroutines.flow.first

class TuningSource(private val context: Context, private val preferences: Preferences) {
    suspend fun get(): Tuning {
        val m = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return Tuning.of(preferences.settings.first().performance, ActivityManager.MemoryInfo().also(m::getMemoryInfo).totalMem, m.isLowRamDevice)
    }
}
