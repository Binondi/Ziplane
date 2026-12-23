package code.bot.bdm.feature.browser

import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.MediaPolicy
import java.net.URI
import java.util.Locale

enum class MediaType {
    VIDEO,
    AUDIO,
    HLS_STREAM,
}

enum class MediaSupportStatus {
    SUPPORTED,
    UNSUPPORTED_YOUTUBE,
    UNSUPPORTED_ENCRYPTED,
}

data class DetectedMediaItem(
    val url: String,
    val fileName: String,
    val type: MediaType,
    val mimeType: String? = null,
    val qualityLabel: String? = null,
    val sizeBytes: Long? = null,
    val supportStatus: MediaSupportStatus = MediaSupportStatus.SUPPORTED,
) {
    val isSupported: Boolean
        get() = supportStatus == MediaSupportStatus.SUPPORTED
}
object MediaDetector {

    private val videoExtensions = setOf("mp4", "webm", "mkv", "m4v", "mov", "avi", "flv", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "aac", "ogg", "opus", "flac", "wav")
    private val hlsExtensions = setOf("m3u8")
    private val hlsMimeTypes = setOf(
        "application/vnd.apple.mpegurl",
        "application/x-mpegurl",
        "audio/mpegurl",
    )
    private val drmExtensions = setOf("mpd", "ism")
    private val drmMimeTypes = setOf(
        "application/dash+xml",
        "application/vnd.ms-sstr+xml",
    )

    private val qualityRegex = Regex("""(2160p|1440p|1080p|720p|480p|360p|240p)""", RegexOption.IGNORE_CASE)

    fun detect(
        url: String,
        mimeType: String? = null,
        contentLengthBytes: Long? = null,
        isEncryptedHint: Boolean = false,
    ): DetectedMediaItem? {
        if (!BrowserUrlUtils.isAllowedScheme(url)) return null

        val normalizedMime = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        val path = extractPath(url)
        val fileName = FileNameSanitizer.sanitize(path.substringAfterLast('/', missingDelimiterValue = "media"))
        val ext = path.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)

        val isYouTube = MediaPolicy.isYouTubeUrl(url)
        val isHls = ext in hlsExtensions || normalizedMime in hlsMimeTypes
        val isDrmManifest = ext in drmExtensions || normalizedMime in drmMimeTypes
        val isVideo = ext in videoExtensions || normalizedMime?.startsWith("video/") == true
        val isAudio = ext in audioExtensions || normalizedMime?.startsWith("audio/") == true

        if (!isHls && !isDrmManifest && !isVideo && !isAudio) {
            return null
        }

        val type = when {
            isHls || isDrmManifest -> MediaType.HLS_STREAM
            isAudio -> MediaType.AUDIO
            else -> MediaType.VIDEO
        }

        val supportStatus = when {
            isYouTube -> MediaSupportStatus.UNSUPPORTED_YOUTUBE
            isEncryptedHint || isDrmManifest -> MediaSupportStatus.UNSUPPORTED_ENCRYPTED
            else -> MediaSupportStatus.SUPPORTED
        }

        val quality = qualityRegex.find(path)?.groupValues?.get(1)?.lowercase(Locale.ROOT)
            ?: if (isHls) "HLS" else null

        val safeSize = contentLengthBytes?.takeIf { it > 0L }

        return DetectedMediaItem(
            url = url,
            fileName = fileName,
            type = type,
            mimeType = normalizedMime,
            qualityLabel = quality,
            sizeBytes = safeSize,
            supportStatus = supportStatus,
        )
    }

    fun addDetectedItem(
        current: List<DetectedMediaItem>,
        item: DetectedMediaItem,
    ): List<DetectedMediaItem> {
        val existingIdx = current.indexOfFirst { it.url == item.url }
        return if (existingIdx == -1) {
            current + item
        } else {
            val existing = current[existingIdx]
            val merged = existing.copy(
                mimeType = item.mimeType ?: existing.mimeType,
                qualityLabel = item.qualityLabel ?: existing.qualityLabel,
                sizeBytes = item.sizeBytes ?: existing.sizeBytes,
                supportStatus = if (item.supportStatus != MediaSupportStatus.SUPPORTED) {
                    item.supportStatus
                } else {
                    existing.supportStatus
                },
            )
            current.toMutableList().apply { set(existingIdx, merged) }
        }
    }

    fun formatSize(sizeBytes: Long?): String? {
        if (sizeBytes == null || sizeBytes <= 0L) return null
        if (sizeBytes < 1024L) return "$sizeBytes B"
        val kb = sizeBytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    private fun extractPath(url: String): String = try {
        URI(url).path.orEmpty()
    } catch (_: Exception) {
        url.substringBefore('?')
    }
}

