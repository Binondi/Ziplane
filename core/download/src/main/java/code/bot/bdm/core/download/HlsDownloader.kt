package code.bot.bdm.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

data class HlsDownloadProgress(
    val completedSegments: Int,
    val totalSegments: Int,
    val downloadedBytes: Long,
)

data class HlsDownloadResult(
    val outputFile: File,
    val totalSegments: Int,
    val totalBytes: Long,
)

class HlsDownloader(
    private val client: OkHttpClient,
) {
    constructor() : this(OkHttpClient())

    suspend fun fetchPlaylist(
        playlistUrl: String,
        headers: Map<String, String> = emptyMap(),
    ): HlsPlaylist = withContext(Dispatchers.IO) {
        MediaPolicy.assertAllowedUrl(playlistUrl)
        val text = fetchText(playlistUrl, headers)
        HlsParser.parse(playlistUrl, text)
    }

    suspend fun download(
        playlistUrl: String,
        outputFile: File,
        workDir: File,
        connections: Int = DownloadDefaults.DEFAULT_CONNECTIONS,
        headers: Map<String, String> = emptyMap(),
        onProgress: ((HlsDownloadProgress) -> Unit)? = null,
    ): HlsDownloadResult = withContext(Dispatchers.IO) {
        MediaPolicy.assertAllowedUrl(playlistUrl)
        require(connections in DownloadDefaults.MIN_CONNECTIONS..DownloadDefaults.MAX_CONNECTIONS) {
            "Connections must be in ${DownloadDefaults.MIN_CONNECTIONS}..${DownloadDefaults.MAX_CONNECTIONS}"
        }

        val mediaPlaylist = resolveToMediaPlaylist(playlistUrl, headers)

        if (mediaPlaylist.isEncrypted) {
            throw UnsupportedMediaException(
                "Encrypted or DRM-protected HLS streams (${mediaPlaylist.encryptionMethod ?: "UNKNOWN"}) are not supported."
            )
        }
        if (mediaPlaylist.segments.isEmpty()) {
            throw DownloadException("HLS playlist contains no downloadable segments.")
        }

        if (!workDir.exists() && !workDir.mkdirs()) {
            throw DownloadException("Failed to create HLS temp directory")
        }
        outputFile.parentFile?.let { parent ->
            if (!parent.exists() && !parent.mkdirs()) {
                throw DownloadException("Failed to create output directory")
            }
        }

        val initFile = mediaPlaylist.initSegmentUrl?.let { initUrl ->
            val file = File(workDir, "init.seg")
            if (!file.exists() || file.length() == 0L) {
                downloadSegmentToFile(initUrl, file, headers)
            }
            file
        }

        val semaphore = Semaphore(connections)
        val total = mediaPlaylist.segments.size
        val lock = Any()
        var completed = 0
        var totalBytes = initFile?.length() ?: 0L

        val segmentFiles = coroutineScope {
            mediaPlaylist.segments.map { segment ->
                async(Dispatchers.IO) {
                    val segFile = File(workDir, "seg_${segment.index.toString().padStart(6, '0')}.seg")
                    semaphore.withPermit {
                        if (!segFile.exists() || segFile.length() == 0L) {
                            downloadSegmentToFile(segment.url, segFile, headers)
                        }
                    }
                    val size = segFile.length()
                    val snapshot = synchronized(lock) {
                        completed++
                        totalBytes += size
                        HlsDownloadProgress(completed, total, totalBytes)
                    }
                    onProgress?.invoke(snapshot)
                    segFile
                }
            }.awaitAll()
        }

        FileOutputStream(outputFile, false).use { out ->
            val buffer = ByteArray(64 * 1024)
            if (initFile != null && initFile.exists()) {
                copyFile(initFile, out, buffer)
            }
            for (segFile in segmentFiles) {
                copyFile(segFile, out, buffer)
            }
            out.flush()
        }

        initFile?.delete()
        for (segFile in segmentFiles) {
            segFile.delete()
        }
        workDir.delete()

        HlsDownloadResult(
            outputFile = outputFile,
            totalSegments = total,
            totalBytes = outputFile.length(),
        )
    }

    private fun resolveToMediaPlaylist(
        url: String,
        headers: Map<String, String>,
    ): HlsPlaylist.Media {
        val parsed = HlsParser.parse(url, fetchText(url, headers))
        return when (parsed) {
            is HlsPlaylist.Media -> parsed
            is HlsPlaylist.Master -> {
                if (parsed.hasEncryptedKey) {
                    throw UnsupportedMediaException("Encrypted or DRM-protected HLS streams are not supported.")
                }
                val best = parsed.variants.firstOrNull()
                    ?: throw DownloadException("HLS master playlist contains no variants.")
                MediaPolicy.assertAllowedUrl(best.url)
                val nested = HlsParser.parse(best.url, fetchText(best.url, headers))
                if (nested !is HlsPlaylist.Media) {
                    throw DownloadException("Nested HLS master playlists are not supported.")
                }
                nested
            }
        }
    }

    private fun fetchText(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to fetch HLS playlist: HTTP ${response.code}")
            }
            return response.body?.string() ?: throw IOException("Empty HLS playlist response")
        }
    }

    private fun downloadSegmentToFile(
        url: String,
        target: File,
        headers: Map<String, String>,
    ) {
        val temp = File(target.parentFile, "${target.name}.tmp")
        val builder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Failed to download HLS segment: HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty HLS segment body")
            FileOutputStream(temp, false).use { out ->
                body.byteStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
        }
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            throw IOException("Failed to commit downloaded HLS segment")
        }
    }

    private fun copyFile(source: File, out: FileOutputStream, buffer: ByteArray) {
        FileInputStream(source).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
            }
        }
    }
}

