package br.com.cleardroid.domain.usecase

import br.com.cleardroid.domain.model.*

object FileClassifier {
    private val archives = setOf("zip", "rar", "7z", "tar", "gz", "xz", "bz2", "iso")
    private val docs = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp", "txt", "rtf", "csv", "epub")
    private val temps = setOf("tmp", "temp", "crdownload", "part", "partial")
    private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp", "dng")
    private val videos = setOf("mp4", "mkv", "3gp", "webm", "avi", "mov")
    private val audios = setOf("mp3", "m4a", "ogg", "opus", "wav", "flac", "aac", "amr")

    fun classify(name: String, mime: String?): Category {
        val ext = name.substringAfterLast('.', "").lowercase()
        val m = mime.orEmpty()
        return when {
            ext in setOf("apk", "apks", "xapk", "apkm") || m == "application/vnd.android.package-archive" -> Category.APK
            ext in temps -> Category.TEMP
            m.startsWith("image/") || ext in images -> Category.IMAGE
            m.startsWith("video/") || ext in videos -> Category.VIDEO
            m.startsWith("audio/") || ext in audios -> Category.AUDIO
            ext in archives -> Category.ARCHIVE
            ext in docs || m.startsWith("text/") || m == "application/pdf" -> Category.DOCUMENT
            else -> Category.OTHER
        }
    }
}
