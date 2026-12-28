package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

/** Condição do dispositivo (não é benchmark de velocidade). Fórmula documentada em docs/PONTUACAO.md. */
object ScoreCalculator {
    fun calculate(d: DeviceInfo, files: FileSummary?, apps: AppSummary?): Score {
        val memory = scale(d.ramAvailablePct, 10.0, 30.0).let { if (d.lowMemory) minOf(it, 20) else it }
        val organization = files?.let {
            100 - scale(if (d.storageTotal > 0) it.recoverable * 100.0 / d.storageTotal else 0.0, 0.0, 10.0)
        }
        val review = apps?.takeIf { it.usageAccess }?.let { (it.large + it.unused).distinct().size }
        return Score(listOf(
            ScoreFactor("Armazenamento", 40, scale(d.storageFreePct, 5.0, 25.0), "${d.storageFreePct.asPct()} do espaço está livre"),
            ScoreFactor("Memória", 25, memory, "${d.ramAvailablePct.asPct()} da RAM disponível no momento" + if (d.lowMemory) "; Android sinaliza memória baixa" else ""),
            ScoreFactor("Organização de arquivos", 20, organization,
                files?.let { "${it.recoverable.asSize()} em cópias, instaladores e temporários" } ?: "Não avaliada: sem acesso aos arquivos"),
            ScoreFactor("Aplicativos", 15, review?.let { (100 - it * 10).coerceAtLeast(0) },
                review?.let { plural(it, "aplicativo para revisar", "aplicativos para revisar") } ?: "Não avaliada: sem acesso aos dados de uso"),
        ))
    }

    /** Converte linearmente [v] entre [lo] (0 pontos) e [hi] (100 pontos). */
    private fun scale(v: Double, lo: Double, hi: Double) = ((v - lo) / (hi - lo) * 100).coerceIn(0.0, 100.0).toInt()
}
