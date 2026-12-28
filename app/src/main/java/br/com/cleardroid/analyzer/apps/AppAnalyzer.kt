package br.com.cleardroid.analyzer.apps

import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.PowerManager
import android.os.Process
import android.os.UserManager
import br.com.cleardroid.compatibility.Compat
import br.com.cleardroid.domain.model.AppSummary
import br.com.cleardroid.domain.model.Limits
import br.com.cleardroid.permissions.PermissionManager
import java.io.File

/** Frequência de uso. Independe do espaço ocupado: são indicadores diferentes. */
enum class Usage(val label: String) {
    FREQUENT("Uso frequente"), OCCASIONAL("Uso ocasional"), RARE("Pouco utilizado"), NONE("Sem uso recente");
    companion object {
        /** [daysOfWeek]: em quantos dos últimos 7 dias foi usado; o Android só guarda o detalhe diário de uma semana. */
        fun of(lastUsed: Long, daysOfWeek: Int, now: Long) = when {
            lastUsed <= 0 -> NONE
            daysOfWeek >= 3 -> FREQUENT
            now - lastUsed <= 30 * Limits.DAY_MS -> OCCASIONAL
            else -> RARE
        }
    }
}

data class AppItem(
    val pkg: String, val name: String, val installed: Long, val system: Boolean, val bytes: Long,
    /** Falso quando [bytes] é só o arquivo de instalação, sem dados nem cache. */
    val fullSize: Boolean,
    /** Nulo: sem acesso aos dados de uso. Zero: nenhum uso registrado no período. */
    val lastUsed: Long?,
    /** Nulo quando o Android não informa. Já está incluído em [bytes]. */
    val cache: Long? = null,
    val usage: Usage? = null,
    /** Parado à força pelo usuário e ainda não reaberto. */
    val stopped: Boolean = false,
    /** Fora da economia de bateria: pode ficar ativo em segundo plano. */
    val unrestricted: Boolean = false,
    val category: String? = null,
) {
    fun unused(now: Long) = !system && lastUsed == 0L && now - installed > Limits.OLD_DAYS * Limits.DAY_MS
}

/** Lista os aplicativos com ícone na tela inicial, que é o conjunto visível sem permissão ampla. */
class AppAnalyzer(private val context: Context, private val permissions: PermissionManager) {
    fun list(): List<AppItem> {
        val pm = context.packageManager
        val usage = if (permissions.usageAccess()) lastUse() else null
        val days = if (usage != null) daysOfWeek() else emptyMap()
        val now = System.currentTimeMillis()
        @Suppress("DEPRECATION")
        val launchers = listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER) // celular e TV
            .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
        return launchers.distinctBy { it.activityInfo.packageName }.filter { it.activityInfo.packageName != context.packageName }.mapNotNull { info ->
            item(info.activityInfo.applicationInfo, usage, days, now)
        }.sortedByDescending { it.bytes }
    }

    fun one(pkg: String): AppItem? {
        val app = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: return null
        val usage = if (permissions.usageAccess()) lastUse() else null
        return item(app, usage, if (usage != null) daysOfWeek() else emptyMap(), System.currentTimeMillis())
    }

    private fun item(app: ApplicationInfo, usage: Map<String, Long>?, days: Map<String, Int>, now: Long): AppItem? {
        val pm = context.packageManager
        return runCatching {
                val full = if (usage != null) fullSize(app) else null
                val last = usage?.let { it[app.packageName] ?: 0L }
                AppItem(app.packageName, app.loadLabel(pm).toString(), pm.getPackageInfo(app.packageName, 0).firstInstallTime,
                    app.flags and ApplicationInfo.FLAG_SYSTEM != 0, full?.first ?: installerSize(app), full != null, last, full?.second,
                    last?.let { Usage.of(it, days[app.packageName] ?: 0, now) }, app.flags and ApplicationInfo.FLAG_STOPPED != 0,
                    (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(app.packageName), category(app))
        }.getOrNull() // desinstalado durante a leitura
    }

    private fun category(app: ApplicationInfo): String? = if (android.os.Build.VERSION.SDK_INT < 26) null else when (app.category) {
        ApplicationInfo.CATEGORY_GAME -> "Jogos"; ApplicationInfo.CATEGORY_AUDIO -> "Música e áudio"; ApplicationInfo.CATEGORY_VIDEO -> "Filmes e vídeo"
        ApplicationInfo.CATEGORY_IMAGE -> "Fotos e imagens"; ApplicationInfo.CATEGORY_SOCIAL -> "Social e comunicação"; ApplicationInfo.CATEGORY_NEWS -> "Notícias"
        ApplicationInfo.CATEGORY_MAPS -> "Mapas e navegação"; ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Produtividade"; else -> null
    }

    fun summarize(items: List<AppItem>): AppSummary {
        val now = System.currentTimeMillis()
        return AppSummary(items.size, permissions.usageAccess(), items.filter { it.fullSize && it.bytes >= Limits.LARGE_APP }.map { it.name },
            items.filter { it.unused(now) }.map { it.name },
            items.sumOf { it.cache ?: 0 }, items.filter { (it.cache ?: 0) >= Limits.HEAVY_CACHE }.sortedByDescending { it.cache }.map { it.name })
    }

    private fun installerSize(app: ApplicationInfo) = File(app.sourceDir).length() + app.splitSourceDirs.orEmpty().sumOf { File(it).length() }

    /** Tamanho total e cache. */
    private fun fullSize(app: ApplicationInfo): Pair<Long, Long>? {
        if (!Compat.appStorageStats) return null
        return runCatching {
            (context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager)
                .queryStatsForPackage(app.storageUuid, app.packageName, Process.myUserHandle()).let { it.appBytes + it.dataBytes to it.cacheBytes }
        }.getOrNull()
    }

    private fun lastUse(): Map<String, Long>? {
        val unlocked = (context.getSystemService(Context.USER_SERVICE) as UserManager).isUserUnlockedCompat()
        if (!unlocked) return null
        val now = System.currentTimeMillis()
        val stats = (context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager)
            .queryAndAggregateUsageStats(now - Limits.OLD_DAYS * Limits.DAY_MS, now)
        // Sem nenhum registro, o Android não forneceu dados; não concluir que tudo está sem uso.
        return stats.takeIf { it.isNotEmpty() }?.filterValues { it.totalTimeInForeground > 0 }?.mapValues { it.value.lastTimeUsed }
    }

    private fun daysOfWeek(): Map<String, Int> {
        val now = System.currentTimeMillis()
        return (context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager)
            .queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 7 * Limits.DAY_MS, now).orEmpty()
            .filter { it.totalTimeInForeground > 0 }.groupBy { it.packageName }.mapValues { (_, v) -> v.distinctBy { it.lastTimeUsed / Limits.DAY_MS }.size }
    }

    private fun UserManager.isUserUnlockedCompat() = android.os.Build.VERSION.SDK_INT < 24 || isUserUnlocked
}
