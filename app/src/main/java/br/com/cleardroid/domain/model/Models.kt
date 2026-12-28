package br.com.cleardroid.domain.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Category(val label: String) {
    IMAGE("Imagens"), VIDEO("Vídeos"), AUDIO("Áudios"), DOCUMENT("Documentos"),
    APK("Instaladores APK"), ARCHIVE("Compactados"), TEMP("Temporários"), OTHER("Outros")
}

/** De onde veio o item; define qual API oficial é usada para excluí-lo. */
enum class Source { MEDIASTORE, SAF }

/**
 * Arquivo encontrado na análise.
 * [identity] é a identidade física (caminho normalizado). Quando é nula, não há como provar que duas
 * entradas são arquivos distintos, e por isso o item nunca entra na busca de duplicados.
 */
@Entity(
    tableName = "files",
    indices = [
        Index("staged", "identity", unique = true), Index("staged", "uri", unique = true),
        Index("size"), Index("dupGroup"),
    ],
)
data class FileItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val source: Source,
    val name: String,
    val location: String,
    val path: String?,
    val identity: String?,
    val size: Long,
    val modified: Long,
    val category: Category,
    val inDownloads: Boolean = false,
    val selected: Boolean = false,
    val dupGroup: String? = null,
    val staged: Boolean = true,
    /** Aplicativo que criou o arquivo, quando a biblioteca de mídia do Android 10+ informa. */
    val owner: String? = null,
)

/** Medição da RAM guardada no histórico local. */
@Entity(tableName = "ram_samples")
data class RamSample(@PrimaryKey val time: Long, val total: Long, val available: Long, val low: Boolean)

enum class Performance(val label: String, val note: String) {
    AUTO("Automático", "Adapta o processamento à memória do aparelho."), ECONOMY("Econômico", "Lotes menores, sem miniaturas, e duplicados só entre 100 KB e 200 MB."),
    FULL("Completo", "Procura duplicados a partir de 1 KB. Pode demorar mais.")
}

/** Quanto trabalho fazer de cada vez. */
data class Tuning(val batch: Int, val page: Int, val minDuplicate: Long, val maxDuplicate: Long, val thumbs: Boolean) {
    companion object {
        val ECONOMY = Tuning(50, 30, 100_000, 200_000_000, false)
        val NORMAL = Tuning(200, 60, Limits.MIN_DUPLICATE, Long.MAX_VALUE, true)
        fun of(mode: Performance, ramTotal: Long, lowRam: Boolean) = when (mode) {
            Performance.ECONOMY -> ECONOMY
            Performance.FULL -> NORMAL.copy(minDuplicate = 1_000)
            Performance.AUTO -> if (lowRam || ramTotal < 2_500_000_000L) ECONOMY else NORMAL
        }
    }
}

data class DeviceInfo(
    val manufacturer: String, val model: String, val release: String, val api: Int, val abi: String,
    val ramTotal: Long, val ramAvailable: Long, val lowMemory: Boolean,
    val storageTotal: Long, val storageFree: Long, val removable: List<String>,
    val uptimeDays: Int, val powerSave: Boolean,
    /** Nulos quando o aparelho ou a versão do Android não informa. */
    val batteryTemp: Double? = null, val thermal: Int? = null, val cpu: Cpu? = null,
) {
    val storageUsedPct get() = if (storageTotal <= 0) 0.0 else 100 - storageFreePct
    val hot get() = (batteryTemp ?: 0.0) >= Limits.HOT_BATTERY || (thermal ?: 0) >= 2
    val storageUsed get() = (storageTotal - storageFree).coerceAtLeast(0)
    val storageFreePct get() = pct(storageFree, storageTotal)
    val ramAvailablePct get() = pct(ramAvailable, ramTotal)
    private fun pct(a: Long, b: Long) = if (b <= 0) 0.0 else a * 100.0 / b
}

/** Amostras curtas do processador inteiro. [sustained]: alto em quase todas as amostras, e não só num pico. */
data class Cpu(val average: Int, val peak: Int, val sustained: Boolean)

/** Limites operacionais de ocupação, em %. Não provam lentidão. */
data class StorageLimits(val attention: Int = 75, val critical: Int = 90) {
    /** Considera também o espaço livre em bytes: pouco espaço absoluto pesa mesmo com porcentagem baixa. */
    fun level(d: DeviceInfo): Level = when {
        d.storageTotal <= 0 -> Level.INFO
        d.storageUsedPct >= critical || d.storageFree < 500_000_000L -> Level.CRITICAL
        d.storageUsedPct >= attention || d.storageFree < 2_000_000_000L -> Level.ATTENTION
        else -> Level.INFO
    }
}

enum class Confidence(val label: String) { HIGH("alta"), MEDIUM("média"), LOW("baixa") }

/** [impact] mede só o efeito no armazenamento; [safety], o quanto é seguro excluir. Ambos de 0 a 100. */
data class Assessment(val impact: Int, val safety: Int, val confidence: Confidence, val reason: String) {
    val impactLabel get() = when { impact >= 80 -> "muito alto"; impact >= 60 -> "alto"; impact >= 40 -> "moderado"; impact >= 20 -> "baixo"; else -> "muito baixo" }
    val safetyLabel get() = when { safety >= 90 -> "muito seguro"; safety >= 70 -> "seguro com ressalvas"; safety >= 40 -> "atenção"; else -> "alto risco" }
    val action get() = when { safety >= 90 -> "Pode entrar na limpeza rápida"; safety >= 70 -> "Excluir com confirmação"; safety >= 40 -> "Revisar individualmente"; else -> "Preservar" }
    val summary get() = "Segurança $safety ($safetyLabel) · Confiança ${confidence.label} · Impacto no espaço $impact ($impactLabel)"
}

data class FolderTotal(val location: String, val count: Int, val bytes: Long)

data class CategoryTotal(val category: Category, val count: Int, val bytes: Long)

data class FileSummary(
    val categories: List<CategoryTotal> = emptyList(),
    val largeCount: Int = 0, val largeBytes: Long = 0,
    val dupGroups: Int = 0, val dupWaste: Long = 0,
    val apkCount: Int = 0, val apkBytes: Long = 0,
    val tempCount: Int = 0, val tempBytes: Long = 0,
    val downloadsCount: Int = 0, val downloadsBytes: Long = 0,
    val oldDownloadsCount: Int = 0, val oldDownloadsBytes: Long = 0,
    val oldDays: Int = Limits.OLD_DAYS, val growing: List<String> = emptyList(),
) {
    val totalCount get() = categories.sumOf { it.count }
    /** Estimativa: cópias excedentes + instaladores + temporários. Arquivos grandes ou antigos não contam. */
    val recoverable get() = dupWaste + apkBytes + tempBytes
}

data class AppSummary(
    val total: Int, val usageAccess: Boolean,
    val large: List<String> = emptyList(), val unused: List<String> = emptyList(),
    val cacheBytes: Long = 0, val cacheHeavy: List<String> = emptyList(),
)

enum class Level(val label: String, val symbol: String) {
    INFO("Informativo", "ⓘ"), ATTENTION("Atenção", "▲"), CRITICAL("Crítico", "■")
}

enum class CheckStatus(val label: String) { DONE("Concluída"), LIMITED("Limitada"), UNSUPPORTED("Não suportada") }

data class Check(val name: String, val status: CheckStatus, val note: String)

data class Cause(
    val id: String, val title: String, val description: String, val evidence: String,
    val level: Level, val impact: String, val action: String, val byApp: Boolean,
)

enum class Destination { LARGE, DUPLICATES, INSTALLERS, DOWNLOADS, APPS, CACHE, FOLDERS, STORAGE_SETTINGS, UPDATES, RESTART, BATTERY, BATTERY_USAGE, PERMISSIONS }

data class Recommendation(
    val id: String, val problem: String, val explanation: String, val action: String,
    val benefit: String, val risk: String, val level: Level, val target: Destination, val byApp: Boolean,
    val assessment: Assessment? = null,
)

/** [value] nulo = dimensão não avaliada; seu peso é redistribuído entre as demais. */
data class ScoreFactor(val name: String, val weight: Int, val value: Int?, val reason: String)

data class Score(val factors: List<ScoreFactor>) {
    val total: Int get() {
        val valid = factors.filter { it.value != null }
        val w = valid.sumOf { it.weight }
        return if (w == 0) 0 else (valid.sumOf { it.weight * it.value!! }.toDouble() / w).let { Math.round(it).toInt() }
    }
    val label get() = when { total >= 80 -> "Boa"; total >= 55 -> "Regular"; else -> "Precisa de atenção" }
}

enum class ScanKind(val label: String) { FULL("Análise completa"), SCHEDULED("Análise agendada (leve)"), PREPARED("Análise agendada com limpeza preparada"), AFTER_CLEANING("Verificação após limpeza") }

data class Report(
    val time: Long, val kind: ScanKind, val device: DeviceInfo, val files: FileSummary?, val apps: AppSummary?,
    val checks: List<Check>, val causes: List<Cause>, val recommendations: List<Recommendation>, val score: Score,
)

enum class ItemStatus(val label: String) { REMOVED("Removido"), FAILED("Falhou"), SKIPPED("Ignorado") }

data class ItemResult(val item: FileItem, val status: ItemStatus, val reason: String)

object Limits {
    const val LARGE_FILE = 50_000_000L
    const val LARGE_APP = 1_000_000_000L
    const val MIN_DUPLICATE = 10_000L
    const val OLD_DAYS = 90
    const val HEAVY_CACHE = 200_000_000L
    const val HOT_BATTERY = 43.0
    const val DAY_MS = 86_400_000L
}
