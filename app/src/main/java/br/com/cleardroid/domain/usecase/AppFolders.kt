package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.FolderTotal

/** Um aplicativo e as pastas compartilhadas em que seus arquivos podem estar. */
class AppScope(val pkg: String, label: String) {
    /** Caminhos relativos ao volume, em minúsculas. */
    val roots: List<List<String>> = listOf(listOf("android", "media", pkg.lowercase())) +
        (setOf(label.trim().lowercase()) + setOfNotNull(ALIASES[pkg])).filter { it.length >= 3 && it !in GENERIC && '/' !in it }
            .flatMap { name -> listOf(listOf(name)) + SHARED.map { listOf(it, name) } }

    fun owns(dirs: List<String>) = roots.any { dirs.startsWith(it) }
    /** A pasta é do aplicativo ou leva até uma pasta dele. */
    fun onRoute(dirs: List<String>) = roots.any { dirs.startsWith(it) || it.startsWith(dirs) }

    /** Condição SQL sobre a tabela de arquivos, com os argumentos. */
    val where: Pair<String, List<String>> by lazy {
        val places = roots.flatMap { r -> VOLUMES.map { v -> (listOf(v) + r).joinToString(SEP).like() } }
        (places.joinToString(" OR ", "(", " OR owner = ?)") { "location LIKE ? ESCAPE '\\' OR location LIKE ? ESCAPE '\\'" }) to places.flatMap { listOf(it, "$it$SEP%") } + pkg
    }

    private fun List<String>.startsWith(other: List<String>) = size >= other.size && other.indices.all { this[it] == other[it] }

    companion object {
        const val SEP = " › "
        val VOLUMES = listOf("Interno", "Cartão ou outro volume")
        private val SHARED = listOf("pictures", "movies", "music", "download", "dcim", "documents")
        /** Nomes que também são pastas comuns: não provam ligação com o aplicativo. */
        private val GENERIC = SHARED.toSet() + setOf("android", "downloads", "camera", "câmera", "fotos", "photos", "galeria", "gallery", "vídeos", "videos", "video", "música", "músicas",
            "audio", "áudio", "áudios", "files", "arquivos", "documentos", "recordings", "gravador", "gravações", "screenshots", "alarms", "notifications", "ringtones", "podcasts", "backup", "backups")
        /** Pastas antigas cujo nome difere do nome exibido hoje. */
        private val ALIASES = mapOf("com.whatsapp" to "whatsapp", "com.whatsapp.w4b" to "whatsapp business", "org.telegram.messenger" to "telegram", "org.telegram.messenger.web" to "telegram",
            "com.facebook.katana" to "facebook", "com.facebook.orca" to "messenger")

        fun dirs(location: String) = location.split(SEP).drop(1).map { it.lowercase() }
    }
}

fun String.like() = replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

/** Monta a navegação a partir das pastas realmente encontradas, pulando níveis que só têm uma subpasta. */
object FolderTree {
    data class Node(val base: String?, val children: List<Child>)
    data class Child(val location: String, val label: String, val count: Int, val bytes: Long)

    fun at(rows: List<FolderTotal>, base: String?): Node {
        val all = rows.map { it.location.split(AppScope.SEP) to it }
        val start = base?.split(AppScope.SEP) ?: common(all.map { it.first })
        if (start.isEmpty()) {
            // Volumes diferentes, sem início em comum.
            return Node(null, all.groupBy { it.first.first() }.map { (_, g) -> child(0, g) }.sortedByDescending { it.bytes })
        }
        val below = all.filter { (p, _) -> p.size > start.size && p.subList(0, start.size) == start }
        return Node(start.joinToString(AppScope.SEP), below.groupBy { it.first[start.size] }.values.map { child(start.size, it) }.sortedByDescending { it.bytes })
    }

    private fun child(depth: Int, group: List<Pair<List<String>, FolderTotal>>): Child {
        val path = common(group.map { it.first })
        return Child(path.joinToString(AppScope.SEP), path.drop(depth).joinToString(AppScope.SEP), group.sumOf { it.second.count }, group.sumOf { it.second.bytes })
    }

    private fun common(paths: List<List<String>>): List<String> = if (paths.isEmpty()) emptyList()
        else paths.first().take(paths.minOf { it.size }).withIndex().takeWhile { (i, part) -> paths.all { it[i] == part } }.map { it.value }
}
