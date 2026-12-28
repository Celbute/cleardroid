package br.com.cleardroid.domain.model

import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val ptBr = Locale("pt", "BR")

/** Tamanho em unidades decimais, como o Android exibe nas configurações. */
fun Long.asSize(): String {
    if (this < 1000) return "$this B"
    var v = this / 1000.0
    for (u in listOf("KB", "MB", "GB")) {
        if (v < 999.5) return String.format(ptBr, if (v < 10) "%.1f %s" else "%.0f %s", v, u)
        v /= 1000
    }
    return String.format(ptBr, "%.1f TB", v)
}

fun Double.asPct(): String = String.format(ptBr, "%.0f%%", this)
fun Long.asDateTime(): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, ptBr).format(Date(this))
fun Long.asTime(): String = DateFormat.getTimeInstance(DateFormat.SHORT, ptBr).format(Date(this))
fun Long.asDate(): String = if (this <= 0) "data desconhecida" else DateFormat.getDateInstance(DateFormat.MEDIUM, ptBr).format(Date(this))
fun plural(n: Int, one: String, many: String) = "$n ${if (n == 1) one else many}"

/** Duas casas em GB, para que diferenças pequenas apareçam na comparação antes e depois. */
fun Long.asPreciseSize(): String = if (this < 1_000_000_000L) asSize() else String.format(ptBr, "%.2f GB", this / 1e9)
