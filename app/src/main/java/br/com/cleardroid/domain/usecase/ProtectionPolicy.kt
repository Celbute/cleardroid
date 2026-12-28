package br.com.cleardroid.domain.usecase

/**
 * Itens que o ClearDroid nunca lista nem exclui. É consultada na análise e outra vez
 * antes de cada exclusão.
 */
object ProtectionPolicy {
    private val blockedPaths = listOf("/android/data/", "/android/obb/", "/whatsapp/databases/", "/whatsapp business/databases/", "/whatsapp/backups/", "/whatsapp business/backups/")
    private val backupName = Regex(""".*\.(crypt\d*|ab|backup|bak|vcf)$""")

    fun isProtected(path: String?, name: String): Boolean {
        val p = path.orEmpty().lowercase().replace("//", "/")
        if (p.split('/').any { it == ".." }) return true
        if (blockedPaths.any { it in p }) return true
        if (p.startsWith("/") && !p.startsWith("/storage/") && !p.startsWith("/sdcard/") && !p.startsWith("/mnt/")) return true
        return backupName.matches(name.lowercase())
    }

    /** Pastas vazias: nunca as da raiz (Músicas, DCIM...), ocultas, do Android ou de aplicativos de mensagem. */
    fun canRemoveEmptyDir(path: String): Boolean {
        val p = path.lowercase()
        val parts = p.removePrefix("/").split('/').filter { it.isNotEmpty() }
        if (parts.size < 2 || parts[0] != "storage") return false
        val inside = parts.drop(if (parts[1] == "emulated") 3 else 2)
        return inside.size >= 2 && inside[0] != "android" && inside.none { it.startsWith(".") } && !RiskEngine.inMessaging(p) && !isProtected("$p/", "")
    }
}
