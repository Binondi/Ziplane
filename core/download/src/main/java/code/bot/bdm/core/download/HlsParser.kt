package code.bot.bdm.core.download

import java.net.URI
import java.util.Locale

sealed interface HlsPlaylist {
    data class Master(
        val variants: List<HlsVariant>,
        val hasEncryptedKey: Boolean = false,
    ) : HlsPlaylist

    data class Media(
        val segments: List<HlsSegment>,
        val initSegmentUrl: String? = null,
        val isEncrypted: Boolean = false,
        val encryptionMethod: String? = null,
        val isVod: Boolean = false,
    ) : HlsPlaylist
}

data class HlsVariant(
    val url: String,
    val bandwidth: Long,
    val resolution: String? = null,
    val codecs: String? = null,
    val name: String? = null,
) {
    val qualityLabel: String
        get() = when {
            !resolution.isNullOrBlank() -> {
                val height = resolution.substringAfter('x', missingDelimiterValue = "")
                if (height.isNotEmpty()) "${height}p" else resolution
            }
            !name.isNullOrBlank() -> name
            bandwidth > 0L -> "${bandwidth / 1000L} kbps"
            else -> "HLS"
        }
}

data class HlsSegment(
    val index: Int,
    val url: String,
    val durationSeconds: Double,
)

class UnsupportedMediaException(message: String) : DownloadException(message)

object MediaPolicy {
    private val blockedHosts = setOf(
        "youtube.com",
        "youtu.be",
        "youtube-nocookie.com",
        "googlevideo.com",
        "ytimg.com",
    )

    fun isYouTubeUrl(url: String): Boolean {
        val host = try {
            URI(url.trim()).host?.lowercase(Locale.ROOT) ?: return false
        } catch (_: Exception) {
            return false
        }
        return blockedHosts.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
    }

    fun assertAllowedUrl(url: String) {
        if (isYouTubeUrl(url)) {
            throw UnsupportedMediaException("YouTube downloads are not supported.")
        }
    }
}

object HlsParser {

    private val bandwidthRegex = Regex("""BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
    private val resolutionRegex = Regex("""RESOLUTION=(\d+x\d+)""", RegexOption.IGNORE_CASE)
    private val codecsRegex = Regex("""CODECS="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val nameRegex = Regex("""NAME="([^"]+)"""", RegexOption.IGNORE_CASE)
    private val keyMethodRegex = Regex("""METHOD=([^,\s]+)""", RegexOption.IGNORE_CASE)
    private val mapUriRegex = Regex("""URI="([^"]+)"""", RegexOption.IGNORE_CASE)

    fun parse(playlistUrl: String, content: String): HlsPlaylist {
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

        val hasStreamInf = lines.any { it.startsWith("#EXT-X-STREAM-INF:") }
        return if (hasStreamInf) {
            parseMaster(playlistUrl, lines)
        } else {
            parseMedia(playlistUrl, lines)
        }
    }

    private fun parseMaster(baseUrl: String, lines: List<String>): HlsPlaylist.Master {
        val variants = mutableListOf<HlsVariant>()
        var hasEncryptedKey = false

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXT-X-SESSION-KEY:")) {
                val method = keyMethodRegex.find(line)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
                if (method != null && method != "NONE") {
                    hasEncryptedKey = true
                }
            } else if (line.startsWith("#EXT-X-STREAM-INF:")) {
                val bandwidth = bandwidthRegex.find(line)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                val resolution = resolutionRegex.find(line)?.groupValues?.get(1)
                val codecs = codecsRegex.find(line)?.groupValues?.get(1)
                val name = nameRegex.find(line)?.groupValues?.get(1)

                val nextUrlLine = lines.drop(i + 1).firstOrNull { !it.startsWith("#") }
                if (nextUrlLine != null) {
                    variants.add(
                        HlsVariant(
                            url = resolveUrl(baseUrl, nextUrlLine),
                            bandwidth = bandwidth,
                            resolution = resolution,
                            codecs = codecs,
                            name = name,
                        ),
                    )
                }
            }
            i++
        }

        val sorted = variants.sortedByDescending { it.bandwidth }
        return HlsPlaylist.Master(variants = sorted, hasEncryptedKey = hasEncryptedKey)
    }

    private fun parseMedia(baseUrl: String, lines: List<String>): HlsPlaylist.Media {
        val segments = mutableListOf<HlsSegment>()
        var initSegmentUrl: String? = null
        var isEncrypted = false
        var encryptionMethod: String? = null
        var isVod = false
        var pendingDuration = 0.0
        var segmentIndex = 0

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-KEY:") -> {
                    val method = keyMethodRegex.find(line)?.groupValues?.get(1)?.uppercase(Locale.ROOT)
                    if (method != null && method != "NONE") {
                        isEncrypted = true
                        encryptionMethod = method
                    }
                }
                line.startsWith("#EXT-X-MAP:") -> {
                    val uri = mapUriRegex.find(line)?.groupValues?.get(1)
                    if (!uri.isNullOrBlank()) {
                        initSegmentUrl = resolveUrl(baseUrl, uri)
                    }
                }
                line.startsWith("#EXT-X-ENDLIST") -> {
                    isVod = true
                }
                line.startsWith("#EXTINF:") -> {
                    val durStr = line.removePrefix("#EXTINF:").substringBefore(',').trim()
                    pendingDuration = durStr.toDoubleOrNull() ?: 0.0
                }
                !line.startsWith("#") -> {
                    segments.add(
                        HlsSegment(
                            index = segmentIndex++,
                            url = resolveUrl(baseUrl, line),
                            durationSeconds = pendingDuration,
                        ),
                    )
                    pendingDuration = 0.0
                }
            }
        }

        return HlsPlaylist.Media(
            segments = segments,
            initSegmentUrl = initSegmentUrl,
            isEncrypted = isEncrypted,
            encryptionMethod = encryptionMethod,
            isVod = isVod,
        )
    }

    fun resolveUrl(baseUrl: String, rawRef: String): String = try {
        URI(baseUrl).resolve(rawRef.trim()).toString()
    } catch (_: Exception) {
        rawRef.trim()
    }
}

