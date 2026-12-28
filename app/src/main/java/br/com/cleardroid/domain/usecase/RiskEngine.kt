package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*
import kotlin.math.log10

/**
 * Regras fixas que avaliam cada arquivo. Só classifica: não seleciona nem exclui nada.
 * As notas estão explicadas em docs/PONTUACAO.md.
 */
object RiskEngine {
    /** A partir desta nota o item pode ser marcado pelo atalho "mais seguros", ainda sujeito à autorização. */
    const val SUGGEST = 80
    private const val WEEK = 7 * Limits.DAY_MS
    private val partial = setOf("crdownload", "part", "partial")
    private val tempDirs = Regex("/(temp|tmp|\\.?cache|\\.temp|\\.tmp)/")

    fun inMessaging(path: String?) = path.orEmpty().lowercase().let { "/android/media/" in it || "whatsapp" in it || "telegram" in it }

    /** [messaging]: alguma cópia do grupo está em pasta de aplicativo de mensagem. */
    fun assess(i: FileItem, now: Long, usedPct: Double, messaging: Boolean = inMessaging(i.path)): Assessment {
        val age = if (i.modified > 0) now - i.modified else -1
        val days = age / Limits.DAY_MS
        fun result(safety: Int, c: Confidence, reason: String) = Assessment(impact(i.size, usedPct), safety, c, reason)
        return when {
            ProtectionPolicy.isProtected(i.path, i.name) -> result(0, Confidence.HIGH, "Item protegido")
            i.dupGroup != null && messaging -> result(55, Confidence.HIGH, "Cópia idêntica, mas ligada a um aplicativo de mensagem")
            i.dupGroup != null -> result(85, Confidence.HIGH, "Cópia idêntica de outro arquivo, confirmada pelo conteúdo")
            i.category == Category.TEMP -> {
                // A extensão sozinha não prova nada: a origem e o tempo parado também contam.
                val known = i.name.substringAfterLast('.').lowercase() in partial || i.inDownloads || tempDirs.containsMatchIn(i.path.orEmpty().lowercase())
                when {
                    known && age >= WEEK -> result(85, Confidence.HIGH, "Temporário ou download incompleto, parado há $days dias")
                    known && age >= Limits.DAY_MS -> result(70, Confidence.MEDIUM, "Temporário recente; pode ser um download pausado")
                    else -> result(45, Confidence.LOW, "Parece temporário só pelo nome")
                }
            }
            i.category == Category.APK -> if (age >= WEEK) result(75, Confidence.HIGH, "Instalador guardado há $days dias")
                else result(60, Confidence.MEDIUM, "Instalador recente")
            i.category == Category.ARCHIVE -> result(50, Confidence.MEDIUM, "Compactado; pode ter a única cópia do conteúdo")
            i.category == Category.DOCUMENT -> result(20, Confidence.MEDIUM, "Documento pessoal")
            i.category == Category.OTHER -> result(10, Confidence.LOW, "Tipo desconhecido")
            i.size >= Limits.LARGE_FILE -> result(45, Confidence.MEDIUM, "Arquivo grande; só você sabe se ainda precisa dele")
            else -> result(30, Confidence.MEDIUM, "Foto, vídeo ou áudio pessoal")
        }
    }

    /** Escala logarítmica de 1 MB (0) a 4 GB (80), com acréscimo quando o armazenamento está cheio. */
    fun impact(bytes: Long, usedPct: Double): Int {
        val base = (log10(bytes.coerceAtLeast(1) / 1e6) / log10(4000.0) * 80).coerceIn(0.0, 80.0)
        val extra = if (base == 0.0) 0 else if (usedPct >= 90) 20 else if (usedPct >= 75) 10 else 0
        return (base + extra).toInt()
    }

    /** Itens que o atalho pode marcar. Mantém sempre a cópia mais antiga de cada grupo. */
    fun safest(items: List<FileItem>, now: Long): List<FileItem> {
        val groups = items.filter { it.dupGroup != null }.groupBy { it.dupGroup }
        val keep = groups.values.map { g -> g.minWith(compareBy({ it.modified }, { it.id })).id }.toSet()
        val messaging = groups.filterValues { g -> g.any { inMessaging(it.path) } }.keys
        return items.filter { i ->
            i.id !in keep && (i.dupGroup == null || groups.getValue(i.dupGroup).size > 1) &&
                assess(i, now, 0.0, i.dupGroup in messaging).let { it.safety >= SUGGEST && it.confidence != Confidence.LOW }
        }
    }
}

/** Compara o tamanho das pastas com uma análise anterior. Só considera pastas presentes nas duas. */
object GrowthDetector {
    private const val MIN_BYTES = 100_000_000L
    fun detect(before: Map<String, Long>, now: List<FolderTotal>): List<Pair<FolderTotal, Long>> = now.mapNotNull { f ->
        val old = before[f.location] ?: return@mapNotNull null
        (f.bytes - old).takeIf { it >= MIN_BYTES && it >= old / 5 }?.let { f to it }
    }.sortedByDescending { it.second }
}
