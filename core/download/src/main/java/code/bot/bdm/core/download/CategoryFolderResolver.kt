package code.bot.bdm.core.download

import java.util.Locale

object CategoryFolderResolver {
    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "m4v", "ts", "m3u8")
    private val audioExtensions = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma")
    private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "md")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")
    private val appExtensions = setOf("apk", "apks", "xapk", "aab")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic")

    fun folderNameFor(fileName: String): String {
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
        return when (ext) {
            in videoExtensions -> "Videos"
            in audioExtensions -> "Audio"
            in documentExtensions -> "Documents"
            in archiveExtensions -> "Archives"
            in appExtensions -> "Apps"
            in imageExtensions -> "Images"
            else -> "Other"
        }
    }
}

