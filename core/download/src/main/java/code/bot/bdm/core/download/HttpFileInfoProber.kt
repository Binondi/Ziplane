package code.bot.bdm.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.net.URLDecoder
import java.util.Locale

data class RemoteFileInfo(
    val fileName: String?,
    val sizeBytes: Long?,
    val mimeType: String?,
    val supportsResume: Boolean,
)

class HttpFileInfoProber(
    private val client: OkHttpClient,
) {
    constructor() : this(OkHttpClient())

    suspend fun probe(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): RemoteFileInfo? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://", ignoreCase = true) &&
            !url.startsWith("https://", ignoreCase = true)
        ) {
            return@withContext null
        }

        val headResult = executeProbe(url, headers, useRangeGet = false)
        if (headResult != null && (!headResult.fileName.isNullOrBlank() || headResult.sizeBytes != null)) {
            return@withContext headResult
        }

        executeProbe(url, headers, useRangeGet = true) ?: headResult
    }

    private fun executeProbe(
        url: String,
        headers: Map<String, String>,
        useRangeGet: Boolean,
    ): RemoteFileInfo? {
        val builder = Request.Builder().url(url)
        var hasAccept = false
        for ((name, value) in headers) {
            if (name.equals("Accept", ignoreCase = true)) hasAccept = true
            builder.header(name, value)
        }
        if (!hasAccept) builder.header("Accept", "*/*")

        if (useRangeGet) {
            builder.header("Range", "bytes=0-0").get()
        } else {
            builder.head()
        }

        return try {
            client.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    return@use null
                }
                parseResponse(response)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseResponse(response: Response): RemoteFileInfo {
        val disposition = response.header("Content-Disposition")
        val fileName = parseContentDispositionFileName(disposition)
        val mimeType = response.header("Content-Type")
            ?.substringBefore(';')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        val contentRangeTotal = response.header("Content-Range")
            ?.substringAfter('/', missingDelimiterValue = "")
            ?.trim()
            ?.toLongOrNull()
            ?.takeIf { it > 0L }

        val contentLength = contentRangeTotal
            ?: response.header("Content-Length")
                ?.trim()
                ?.toLongOrNull()
                ?.takeIf { it > 0L }

        val supportsResume = response.code == 206 ||
            response.header("Accept-Ranges")?.equals("bytes", ignoreCase = true) == true

        return RemoteFileInfo(
            fileName = fileName,
            sizeBytes = contentLength,
            mimeType = mimeType,
            supportsResume = supportsResume,
        )
    }

    companion object {
        private val filenameStarRegex = Regex(
            """filename\*\s*=\s*([^;]+)""",
            RegexOption.IGNORE_CASE,
        )
        // Standard filename="quoted name" or filename=unquoted
        private val filenameRegex = Regex(
            """filename\s*=\s*(?:"([^"]+)"|([^;\s]+))""",
            RegexOption.IGNORE_CASE,
        )

        fun parseContentDispositionFileName(header: String?): String? {
            if (header.isNullOrBlank()) return null

            val starMatch = filenameStarRegex.find(header)?.groupValues?.get(1)?.trim()
            if (!starMatch.isNullOrEmpty()) {
                val cleanedStar = starMatch.trim('"')
                val encodedPart = cleanedStar.substringAfter("''", missingDelimiterValue = cleanedStar)
                val charset = cleanedStar.substringBefore("''", missingDelimiterValue = "UTF-8")
                    .ifBlank { "UTF-8" }
                val decoded = try {
                    URLDecoder.decode(encodedPart, charset)
                } catch (_: Exception) {
                    try {
                        URLDecoder.decode(encodedPart, Charsets.UTF_8.name())
                    } catch (_: Exception) {
                        encodedPart
                    }
                }
                if (decoded.isNotBlank()) {
                    return FileNameSanitizer.sanitize(decoded)
                }
            }

            val match = filenameRegex.find(header)
            val raw = match?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
                ?: match?.groupValues?.get(2)?.takeIf { it.isNotBlank() }
                ?: return null

            val decoded = if (raw.contains('%')) {
                try {
                    URLDecoder.decode(raw, Charsets.UTF_8.name())
                } catch (_: Exception) {
                    raw
                }
            } else {
                raw
            }
            return FileNameSanitizer.sanitize(decoded.trim())
        }

        fun extractFileNameFromUrl(url: String): String? {
            return try {
                val path = java.net.URI(url).rawPath ?: return null
                val rawSegment = path.substringAfterLast('/', missingDelimiterValue = "").trim()
                if (rawSegment.isEmpty()) return null
                val decoded = try {
                    URLDecoder.decode(rawSegment, Charsets.UTF_8.name())
                } catch (_: Exception) {
                    rawSegment
                }
                val sanitized = FileNameSanitizer.sanitize(decoded)
                sanitized.takeIf { it.contains('.') && !it.endsWith(".bin", ignoreCase = true) }
            } catch (_: Exception) {
                null
            }
        }

        fun extensionFromMime(mimeType: String?): String? {
            if (mimeType.isNullOrBlank()) return null
            return when (mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)) {
                "video/x-matroska", "video/matroska" -> "mkv"
                "video/mp4" -> "mp4"
                "video/webm" -> "webm"
                "audio/mpeg" -> "mp3"
                "audio/mp4" -> "m4a"
                "audio/flac" -> "flac"
                "application/pdf" -> "pdf"
                "application/zip" -> "zip"
                "application/vnd.android.package-archive" -> "apk"
                "application/x-7z-compressed" -> "7z"
                "application/x-rar-compressed" -> "rar"
                else -> null
            }
        }
    }
}

