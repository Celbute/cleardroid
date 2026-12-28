package br.com.cleardroid.data.preferences

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

enum class ThemeMode(val label: String, val night: Int) {
    SYSTEM("Igual ao do aparelho", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
    LIGHT("Claro", AppCompatDelegate.MODE_NIGHT_NO),
    DARK("Escuro", AppCompatDelegate.MODE_NIGHT_YES),
}

/** Usa SharedPreferences porque o tema precisa ser lido antes de a primeira tela aparecer. */
class ThemePreference(context: Context) {
    private val prefs = context.getSharedPreferences("theme", Context.MODE_PRIVATE)
    var mode: ThemeMode
        get() = ThemeMode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: ThemeMode.SYSTEM
        set(value) { prefs.edit().putString("mode", value.name).apply(); apply() }
    fun apply() = AppCompatDelegate.setDefaultNightMode(mode.night)
}
