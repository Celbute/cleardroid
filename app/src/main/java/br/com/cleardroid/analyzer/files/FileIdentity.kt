package br.com.cleardroid.analyzer.files

/**
 * Converte caminhos e IDs de documentos numa identidade única por arquivo físico. Evita que o mesmo
 * arquivo, visto por duas APIs, pareça uma cópia duplicada de si mesmo.
 */
object FileIdentity {
    /** Raiz do armazenamento interno do usuário atual; ajustada na abertura do app (perfis usam outro número). */
    var primary = "/storage/emulated/0"

    fun normalize(path: String): String = path
        .replace(Regex("/+"), "/")
        .replace(Regex("^(/sdcard|/mnt/sdcard|/storage/sdcard0|/storage/emulated/legacy|/storage/self/primary)(?=/|$)"), primary)
        .replace(Regex("^/mnt/media_rw/"), "/storage/")
        .lowercase()

    fun trimRoot(dir: String) = if (dir.startsWith(primary)) dir.removePrefix(primary) else "/" + dir.substringAfterLast('/')

    /** Caminho de um documento do ExternalStorageProvider ("primary:Pasta/arq") ou nulo. */
    fun pathFromDocument(authority: String?, docId: String): String? = when {
        authority == "com.android.externalstorage.documents" && ':' in docId -> {
            val (volume, relative) = docId.split(':', limit = 2)
            when (volume) {
                "primary" -> "$primary/$relative"
                "home" -> "$primary/Documents/$relative"
                else -> "/storage/$volume/$relative"
            }
        }
        docId.startsWith("raw:/") -> docId.removePrefix("raw:")
        else -> null
    }

    fun isDownloads(path: String?) = path != null && Regex("/downloads?/").containsMatchIn(normalize(path))
}
