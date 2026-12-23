package code.bot.bdm.feature.downloads

import androidx.compose.runtime.Immutable
import code.bot.bdm.core.download.DownloadStatus
import code.bot.bdm.core.download.SegmentState
import java.net.URI
import java.util.Locale

enum class DownloadTab {
    ALL,
    ACTIVE,
    DONE,
}

enum class DownloadSortOrder {
    NEWEST,
    OLDEST,
    NAME_ASC,
    SIZE_DESC,
    PROGRESS_DESC,
}

enum class DownloadCategory {
    ALL,
    VIDEO,
    AUDIO,
    DOCUMENTS,
    ARCHIVES,
    APPS,
    IMAGES,
    OTHER,
}

@Immutable
data class DownloadItemUi(
    val id: String,
    val fileName: String,
    val sourceHost: String,
    val sourceUrl: String = "",
    val targetPath: String,
    val displayPath: String = targetPath,
    val status: DownloadStatus,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long = 0L,
    val avgSpeedBytesPerSec: Long = 0L,
    val connections: Int = 8,
    val createdAtEpochMs: Long = 0L,
    val errorMessage: String? = null,
    val segments: List<SegmentState> = emptyList(),
    val category: DownloadCategory = DownloadsFilterEngine.classifyCategory(fileName),
) {
    val progressFraction: Float
        get() = when {
            status == DownloadStatus.COMPLETED -> 1f
            totalBytes > 0L -> (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    val isActiveTabItem: Boolean
        get() = status == DownloadStatus.RUNNING ||
            status == DownloadStatus.QUEUED ||
            status == DownloadStatus.SCHEDULED ||
            status == DownloadStatus.WAITING_NETWORK ||
            status == DownloadStatus.PAUSED

    val isDoneTabItem: Boolean
        get() = status == DownloadStatus.COMPLETED ||
            status == DownloadStatus.FAILED ||
            status == DownloadStatus.CANCELLED

    val etaSeconds: Long?
        get() {
            if (status != DownloadStatus.RUNNING || speedBytesPerSec <= 0L || totalBytes <= 0L) {
                return null
            }
            val remaining = (totalBytes - downloadedBytes).coerceAtLeast(0L)
            return remaining / speedBytesPerSec
        }
}

@Immutable
data class DownloadsCallbacks(
    val onOpen: (DownloadItemUi) -> Unit,
    val onShare: (DownloadItemUi) -> Unit,
    val onRename: (DownloadItemUi, String) -> Unit,
    val onDelete: (Set<String>, Boolean) -> Unit,
    val onPause: (DownloadItemUi) -> Unit,
    val onResume: (DownloadItemUi) -> Unit,
    val onRedownload: (DownloadItemUi) -> Unit = {},
    val onRefreshLink: (DownloadItemUi, String) -> Unit = { _, _ -> },
    val onRefreshLinkInBrowser: (DownloadItemUi) -> Unit = {},
    val onPauseSelected: (Set<String>) -> Unit,
    val onResumeSelected: (Set<String>) -> Unit,
    val onCancelSelected: (Set<String>) -> Unit,
    val onDismissError: () -> Unit = {},
)

object DownloadsFilterEngine {

    private val videoExtensions = setOf("mp4", "mkv", "webm", "avi", "mov", "flv", "m4v", "ts")
    private val audioExtensions = setOf("mp3", "m4a", "flac", "wav", "ogg", "opus", "aac", "wma")
    private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "epub", "md")
    private val archiveExtensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso")
    private val appExtensions = setOf("apk", "apks", "xapk", "aab")
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic")

    fun classifyCategory(fileName: String): DownloadCategory {
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
        return when (ext) {
            in videoExtensions -> DownloadCategory.VIDEO
            in audioExtensions -> DownloadCategory.AUDIO
            in documentExtensions -> DownloadCategory.DOCUMENTS
            in archiveExtensions -> DownloadCategory.ARCHIVES
            in appExtensions -> DownloadCategory.APPS
            in imageExtensions -> DownloadCategory.IMAGES
            else -> DownloadCategory.OTHER
        }
    }

    fun extractHost(url: String): String = try {
        URI(url).host.orEmpty()
    } catch (_: Exception) {
        ""
    }

    fun filterAndSort(
        items: List<DownloadItemUi>,
        tab: DownloadTab,
        category: DownloadCategory,
        query: String,
        sortOrder: DownloadSortOrder,
    ): List<DownloadItemUi> {
        val trimmedQuery = query.trim()

        val filtered = items.asSequence()
            .filter { item ->
                when (tab) {
                    DownloadTab.ALL -> true
                    DownloadTab.ACTIVE -> item.isActiveTabItem
                    DownloadTab.DONE -> item.isDoneTabItem
                }
            }
            .filter { item ->
                category == DownloadCategory.ALL || item.category == category
            }
            .filter { item ->
                trimmedQuery.isEmpty() ||
                    item.fileName.contains(trimmedQuery, ignoreCase = true) ||
                    item.sourceHost.contains(trimmedQuery, ignoreCase = true)
            }
            .toList()

        return when (sortOrder) {
            DownloadSortOrder.NEWEST -> filtered.sortedByDescending { it.createdAtEpochMs }
            DownloadSortOrder.OLDEST -> filtered.sortedBy { it.createdAtEpochMs }
            DownloadSortOrder.NAME_ASC -> filtered.sortedBy { it.fileName.lowercase(Locale.ROOT) }
            DownloadSortOrder.SIZE_DESC -> filtered.sortedByDescending {
                if (it.totalBytes > 0L) it.totalBytes else it.downloadedBytes
            }
            DownloadSortOrder.PROGRESS_DESC -> filtered.sortedByDescending { it.progressFraction }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "—"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatSpeed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSecond)}/s"
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return "—"
        val hours = seconds / 3600L
        val minutes = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, secs)
            else -> String.format(Locale.US, "%ds", secs)
        }
    }
}

