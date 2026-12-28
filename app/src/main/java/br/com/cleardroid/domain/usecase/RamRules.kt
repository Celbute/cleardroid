package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

/** Leitura da RAM feita pelo Android. [free] é a parte sem uso nenhum; [available] inclui o que o sistema libera quando precisa. */
data class Ram(val time: Long, val total: Long, val available: Long, val threshold: Long, val low: Boolean, val free: Long? = null) {
    val used get() = (total - available).coerceAtLeast(0)
    val usedPct get() = if (total <= 0) 0.0 else used * 100.0 / total
}

enum class Pressure(val label: String, val level: Level) { NORMAL("Normal", Level.INFO), MODERATE("Moderada", Level.ATTENTION), HIGH("Alta", Level.CRITICAL) }

enum class RamTarget { APPS, UNRESTRICTED, STORAGE, RESTART }

data class RamFinding(val title: String, val body: String, val level: Level, val target: RamTarget? = null)

enum class RamAlert { LOW, RECURRING }

/** Regras fixas sobre a RAM. Memória ocupada, sozinha, não é problema. */
object RamRules {
    const val DEFAULT_LIMIT = 15
    private const val OWN_HIGH = 250_000_000L

    /** Alta só quando o próprio Android sinaliza; moderada abaixo do [limit] escolhido, em % disponível. */
    fun pressure(total: Long, available: Long, low: Boolean, limit: Int) = when {
        low -> Pressure.HIGH
        total > 0 && available * 100 < total * limit -> Pressure.MODERATE
        else -> Pressure.NORMAL
    }
    fun pressure(r: Ram, limit: Int) = pressure(r.total, r.available, r.low, limit)
    private fun pressure(s: RamSample, limit: Int) = pressure(s.total, s.available, s.low, limit)

    /** Ao menos três medições com pressão nas últimas 24 horas, somando metade ou mais das medições do período. */
    fun recurring(samples: List<RamSample>, limit: Int, now: Long): Boolean {
        val day = samples.filter { it.time in now - Limits.DAY_MS..now }
        val bad = day.count { pressure(it, limit) != Pressure.NORMAL }
        return bad >= 3 && bad * 2 >= day.size
    }

    fun alert(current: Ram, samples: List<RamSample>, limit: Int): RamAlert? = when {
        pressure(current, limit) == Pressure.NORMAL -> null
        recurring(samples, limit, current.time) -> RamAlert.RECURRING
        else -> RamAlert.LOW
    }

    fun findings(r: Ram, limit: Int, samples: List<RamSample>, storage: Level, uptimeDays: Int, unrestricted: List<String>, own: Long?): List<RamFinding> = buildList {
        val p = pressure(r, limit)
        val numbers = "${r.available.asSize()} disponíveis de ${r.total.asSize()}."
        add(when (p) {
            Pressure.HIGH -> RamFinding("Memória disponível baixa", "$numbers O Android sinaliza que está com pouca memória e já fecha aplicativos por conta própria. Encerre só o que você não está usando.", Level.CRITICAL, RamTarget.APPS)
            Pressure.MODERATE -> RamFinding("Memória perto do limite", "$numbers Está abaixo do limite de $limit% que você definiu, mas o Android ainda não sinaliza falta de memória.", Level.ATTENTION, RamTarget.APPS)
            Pressure.NORMAL -> RamFinding("A memória está normal", "$numbers Memória ocupada ajuda os aplicativos a abrirem mais rápido. Não é preciso encerrar nada agora.", Level.INFO)
        })
        val often = recurring(samples, limit, r.time)
        if (often) add(RamFinding("Pouca memória com frequência", "Boa parte das medições das últimas 24 horas ficou com pouca memória. Vale rever quais aplicativos você mantém instalados.", Level.ATTENTION, RamTarget.APPS))
        if (unrestricted.isNotEmpty()) add(RamFinding(plural(unrestricted.size, "aplicativo sem restrição de bateria", "aplicativos sem restrição de bateria"),
            unrestricted.take(5).joinToString() + (if (unrestricted.size > 5) " e outros" else "") + ". Podem ficar ativos em segundo plano. Isso pode ser necessário, como em relógios e alarmes.",
            if (p == Pressure.NORMAL) Level.INFO else Level.ATTENTION, RamTarget.UNRESTRICTED))
        if (storage != Level.INFO) add(RamFinding("Pouco espaço de armazenamento", "É outro problema, separado da RAM, mas também pode deixar o aparelho lento. Liberar arquivos não aumenta a RAM.", storage, RamTarget.STORAGE))
        if (own != null && own >= OWN_HIGH) add(RamFinding("O próprio ClearDroid está usando bastante memória", "${own.asSize()} agora. Feche e abra o ClearDroid para liberar.", Level.ATTENTION))
        if (p != Pressure.NORMAL && (often || uptimeDays >= 7)) add(RamFinding("Reinicie o aparelho", "Ele está ligado há ${plural(uptimeDays, "dia", "dias")}. Reiniciar encerra tudo de forma segura e costuma resolver problemas que persistem.", Level.ATTENTION, RamTarget.RESTART))
    }
}
