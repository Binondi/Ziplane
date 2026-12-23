package code.bot.bdm.core.download

import java.io.File

object DownloadDefaults {
    const val MIN_CONNECTIONS = 1
    const val MAX_CONNECTIONS = 16
    const val DEFAULT_CONNECTIONS = 8
    const val DEFAULT_MIN_SPLIT_BYTES = 256L * 1024L
    const val DEFAULT_BUFFER_SIZE_BYTES = 64 * 1024
    const val DEFAULT_PROGRESS_SAVE_INTERVAL_MS = 500L
}

data class DownloadRequest(
    val url: String,
    val targetFile: File,
    val connections: Int = DownloadDefaults.DEFAULT_CONNECTIONS,
    val headers: Map<String, String> = emptyMap(),
    val minSplitBytes: Long = DownloadDefaults.DEFAULT_MIN_SPLIT_BYTES,
    val bufferSizeBytes: Int = DownloadDefaults.DEFAULT_BUFFER_SIZE_BYTES,
    val progressSaveIntervalMs: Long = DownloadDefaults.DEFAULT_PROGRESS_SAVE_INTERVAL_MS,
    val bandwidthLimiter: BandwidthLimiter? = null,
) {
    init {
        require(url.isNotBlank()) { "Download URL must not be blank" }
        require(connections in DownloadDefaults.MIN_CONNECTIONS..DownloadDefaults.MAX_CONNECTIONS) {
            "Connections must be between ${DownloadDefaults.MIN_CONNECTIONS} and ${DownloadDefaults.MAX_CONNECTIONS}, got $connections"
        }
        require(minSplitBytes >= 2L) { "minSplitBytes must be at least 2, got $minSplitBytes" }
        require(bufferSizeBytes > 0) { "bufferSizeBytes must be positive, got $bufferSizeBytes" }
        require(progressSaveIntervalMs >= 0L) {
            "progressSaveIntervalMs must be non-negative, got $progressSaveIntervalMs"
        }
    }
}

data class SegmentState(
    val index: Int,
    val start: Long,
    val end: Long,
    val downloaded: Long = 0L,
) {
    init {
        require(index >= 0) { "Segment index must be non-negative, got $index" }
        require(start >= 0L) { "Segment start must be non-negative, got $start" }
        require(end >= start) { "Segment end ($end) must be >= start ($start)" }
        val maxLen = end - start + 1L
        require(downloaded in 0L..maxLen) {
            "Segment downloaded ($downloaded) must be in 0..$maxLen"
        }
    }

    val length: Long get() = end - start + 1L
    val currentOffset: Long get() = start + downloaded
    val remaining: Long get() = length - downloaded
    val isComplete: Boolean get() = downloaded >= length
}

data class DownloadMetadata(
    val totalBytes: Long?,
    val acceptRanges: Boolean,
    val etag: String?,
    val lastModified: String?,
)

data class DownloadProgressState(
    val downloadedBytes: Long,
    val totalBytes: Long?,
    val activeConnections: Int,
    val splitCount: Int,
    val segments: List<SegmentState>,
    val usedSegmentedMode: Boolean,
)

data class DownloadResult(
    val file: File,
    val totalBytes: Long,
    val segmentsUsed: Int,
    val splitCount: Int,
    val usedSegmentedMode: Boolean,
)

open class DownloadException(message: String, cause: Throwable? = null) : Exception(message, cause)

class RangeNotSupportedException(message: String) : DownloadException(message)

class SegmentAccessDeniedException(message: String) : DownloadException(message)

