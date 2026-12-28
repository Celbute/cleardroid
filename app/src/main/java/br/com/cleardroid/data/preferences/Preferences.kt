package br.com.cleardroid.data.preferences

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import br.com.cleardroid.domain.model.Limits
import br.com.cleardroid.domain.model.Performance
import br.com.cleardroid.domain.model.StorageLimits
import br.com.cleardroid.domain.usecase.RamRules
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

enum class Schedule(val label: String, val days: Long) { OFF("Desativado", 0), DAILY("Diariamente", 1), WEEKLY("Semanalmente", 7), MONTHLY("Mensalmente", 30) }

enum class Notice(val key: String, val label: String) {
    STORAGE("n_storage", "Armazenamento perto do limite"), SCHEDULED("n_scheduled", "Análise agendada concluída"),
    RECOMMENDATION("n_recs", "Recomendações relevantes"), OPERATION("n_operation", "Resultado das limpezas"),
    REVIEW("n_review", "Muitos arquivos grandes ou downloads acumulados"), RESCAN("n_rescan", "Nova análise recomendada"), MEMORY("n_memory", "Pouca memória RAM")
}

data class Settings(val schedule: Schedule, val notices: Set<Notice>, val prepare: Boolean, val limits: StorageLimits, val oldDays: Int,
    val performance: Performance, val ramLimit: Int, /** Zero: sem verificação periódica. */ val ramMinutes: Int,
    val tips: Boolean = true)

class Preferences(private val context: Context) {
    private val prepare = booleanPreferencesKey("prepare_cleaning")
    private val attention = intPreferencesKey("storage_attention")
    private val critical = intPreferencesKey("storage_critical")
    private val oldDays = intPreferencesKey("old_days")
    private val performance = stringPreferencesKey("performance")
    private val ramLimit = intPreferencesKey("ram_limit")
    private val ramMinutes = intPreferencesKey("ram_minutes")
    private val tips = booleanPreferencesKey("tips")
    private val hiddenTips = stringSetPreferencesKey("tips_hidden")
    private val schedule = stringPreferencesKey("schedule")
    val settings = context.store.data.map { p ->
        Settings(Schedule.entries.firstOrNull { it.name == p[schedule] } ?: Schedule.OFF,
            Notice.entries.filter { p[booleanPreferencesKey(it.key)] ?: true }.toSet(), p[prepare] ?: true,
            StorageLimits(p[attention] ?: 75, p[critical] ?: 90), p[oldDays] ?: Limits.OLD_DAYS,
            Performance.entries.firstOrNull { it.name == p[performance] } ?: Performance.AUTO, p[ramLimit] ?: RamRules.DEFAULT_LIMIT, p[ramMinutes] ?: 0, p[tips] ?: true)
    }
    suspend fun setSchedule(s: Schedule) { context.store.edit { it[schedule] = s.name } }
    suspend fun setLimits(l: StorageLimits) { context.store.edit { it[attention] = l.attention; it[critical] = l.critical } }
    suspend fun setOldDays(days: Int) { context.store.edit { it[oldDays] = days } }
    suspend fun setPerformance(m: Performance) { context.store.edit { it[performance] = m.name } }
    suspend fun setRamLimit(pct: Int) { context.store.edit { it[ramLimit] = pct } }
    suspend fun setRamMinutes(minutes: Int) { context.store.edit { it[ramMinutes] = minutes } }
    /** Verdadeiro no máximo uma vez a cada [gap]; evita avisos repetidos. */
    suspend fun due(key: String, gap: Long, now: Long): Boolean {
        val last = longPreferencesKey("last_$key"); var ok = false
        context.store.edit { p -> ok = (p[last] ?: 0).let { it > now || now - it >= gap }; if (ok) p[last] = now }
        return ok
    }
    /** Religar as dicas traz de volta as que foram dispensadas. */
    suspend fun setTips(on: Boolean) { context.store.edit { it[tips] = on; if (on) it.remove(hiddenTips) } }
    suspend fun hideTip(id: String) { context.store.edit { it[hiddenTips] = it[hiddenTips].orEmpty() + id } }
    suspend fun showsTip(id: String) = context.store.data.first().let { it[tips] != false && id !in it[hiddenTips].orEmpty() }
    suspend fun setPrepare(on: Boolean) { context.store.edit { it[prepare] = on } }
    suspend fun setNotice(n: Notice, on: Boolean) { context.store.edit { it[booleanPreferencesKey(n.key)] = on } }
}
