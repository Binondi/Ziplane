package code.bot.bdm.core.download

enum class DownloadStatus {
    QUEUED,
    SCHEDULED,
    WAITING_NETWORK,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class QueueSettings(
    val maxActiveDownloads: Int = DEFAULT_MAX_ACTIVE,
    val wifiOnly: Boolean = false,
    val speedLimitBytesPerSec: Long = 0L,
) {
    init {
        require(maxActiveDownloads in MIN_MAX_ACTIVE..MAX_MAX_ACTIVE) {
            "maxActiveDownloads must be in $MIN_MAX_ACTIVE..$MAX_MAX_ACTIVE, got $maxActiveDownloads"
        }
        require(speedLimitBytesPerSec >= 0L) {
            "speedLimitBytesPerSec must be non-negative, got $speedLimitBytesPerSec"
        }
    }

    companion object {
        const val MIN_MAX_ACTIVE = 1
        const val MAX_MAX_ACTIVE = 8
        const val DEFAULT_MAX_ACTIVE = 3
    }
}

data class QueuedDownload(
    val id: String,
    val url: String,
    val targetPath: String,
    val fileName: String,
    val connections: Int = DownloadDefaults.DEFAULT_CONNECTIONS,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val scheduledAtEpochMs: Long? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
) {
    val isPendingRecovery: Boolean
        get() = status == DownloadStatus.QUEUED ||
            status == DownloadStatus.RUNNING ||
            status == DownloadStatus.WAITING_NETWORK ||
            status == DownloadStatus.SCHEDULED
}

object DownloadQueuePlanner {

    fun selectNextToStart(
        items: List<QueuedDownload>,
        settings: QueueSettings,
        isNetworkAvailable: Boolean,
        isUnmeteredWifi: Boolean,
        nowEpochMs: Long,
    ): List<QueuedDownload> {
        if (!isNetworkAvailable) return emptyList()
        if (settings.wifiOnly && !isUnmeteredWifi) return emptyList()

        val activeCount = items.count { it.status == DownloadStatus.RUNNING }
        val slotsAvailable = (settings.maxActiveDownloads - activeCount).coerceAtLeast(0)
        if (slotsAvailable == 0) return emptyList()

        return items
            .asSequence()
            .filter { item ->
                when (item.status) {
                    DownloadStatus.QUEUED, DownloadStatus.WAITING_NETWORK -> true
                    DownloadStatus.SCHEDULED -> {
                        val dueAt = item.scheduledAtEpochMs ?: 0L
                        dueAt <= nowEpochMs
                    }
                    else -> false
                }
            }
            .sortedWith(
                compareBy(
                    { it.scheduledAtEpochMs ?: Long.MIN_VALUE },
                    { it.createdAtEpochMs },
                )
            )
            .take(slotsAvailable)
            .toList()
    }

    fun nextScheduledEpochMs(items: List<QueuedDownload>, nowEpochMs: Long): Long? =
        items
            .asSequence()
            .filter { it.status == DownloadStatus.SCHEDULED }
            .mapNotNull { it.scheduledAtEpochMs }
            .filter { it > nowEpochMs }
            .minOrNull()
}

