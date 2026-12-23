package code.bot.bdm.core.download

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueAndLimiterTest {

    @Test
    fun plannerRespectsMaxActiveLimit() {
        val items = listOf(
            item("1", DownloadStatus.RUNNING, createdAt = 1L),
            item("2", DownloadStatus.QUEUED, createdAt = 2L),
            item("3", DownloadStatus.QUEUED, createdAt = 3L),
            item("4", DownloadStatus.QUEUED, createdAt = 4L),
        )
        val settings = QueueSettings(maxActiveDownloads = 2, wifiOnly = false)

        val selected = DownloadQueuePlanner.selectNextToStart(
            items = items,
            settings = settings,
            isNetworkAvailable = true,
            isUnmeteredWifi = false,
            nowEpochMs = 100L,
        )

        assertEquals(listOf("2"), selected.map { it.id })
    }

    @Test
    fun plannerBlocksAllDownloadsWhenWifiOnlyAndOnMeteredNetwork() {
        val items = listOf(
            item("1", DownloadStatus.QUEUED, createdAt = 1L),
            item("2", DownloadStatus.WAITING_NETWORK, createdAt = 2L),
        )
        val settings = QueueSettings(maxActiveDownloads = 3, wifiOnly = true)

        val blocked = DownloadQueuePlanner.selectNextToStart(
            items = items,
            settings = settings,
            isNetworkAvailable = true,
            isUnmeteredWifi = false,
            nowEpochMs = 100L,
        )
        assertTrue(blocked.isEmpty())

        val allowed = DownloadQueuePlanner.selectNextToStart(
            items = items,
            settings = settings,
            isNetworkAvailable = true,
            isUnmeteredWifi = true,
            nowEpochMs = 100L,
        )
        assertEquals(listOf("1", "2"), allowed.map { it.id })
    }

    @Test
    fun plannerRespectsScheduledTimeAndNextScheduledEpoch() {
        val items = listOf(
            item("due", DownloadStatus.SCHEDULED, createdAt = 1L, scheduledAt = 50L),
            item("future1", DownloadStatus.SCHEDULED, createdAt = 2L, scheduledAt = 500L),
            item("future2", DownloadStatus.SCHEDULED, createdAt = 3L, scheduledAt = 250L),
            item("paused", DownloadStatus.PAUSED, createdAt = 4L),
        )
        val settings = QueueSettings(maxActiveDownloads = 3)

        val selected = DownloadQueuePlanner.selectNextToStart(
            items = items,
            settings = settings,
            isNetworkAvailable = true,
            isUnmeteredWifi = true,
            nowEpochMs = 100L,
        )
        assertEquals(listOf("due"), selected.map { it.id })
        assertEquals(250L, DownloadQueuePlanner.nextScheduledEpochMs(items, nowEpochMs = 100L))
        assertNull(DownloadQueuePlanner.nextScheduledEpochMs(items, nowEpochMs = 1000L))
    }

    @Test
    fun plannerReturnsEmptyWhenOffline() {
        val items = listOf(item("1", DownloadStatus.QUEUED, createdAt = 1L))
        val selected = DownloadQueuePlanner.selectNextToStart(
            items = items,
            settings = QueueSettings(),
            isNetworkAvailable = false,
            isUnmeteredWifi = false,
            nowEpochMs = 100L,
        )
        assertTrue(selected.isEmpty())
    }

    @Test
    fun bandwidthLimiterDoesNotDelayWhenUnlimited() = runTest {
        val sleptMillis = mutableListOf<Long>()
        val limiter = BandwidthLimiter(
            bytesPerSecond = 0L,
            clockNanos = { 0L },
            sleeper = { sleptMillis.add(it) },
        )

        limiter.acquire(1024 * 1024)
        assertTrue(sleptMillis.isEmpty())
    }

    @Test
    fun bandwidthLimiterDelaysSubsequentAcquireToRespectRate() = runTest {
        var fakeTimeNanos = 0L
        val sleptMillis = mutableListOf<Long>()
        val limiter = BandwidthLimiter(
            bytesPerSecond = 1_000L, // 1 byte per ms
            clockNanos = { fakeTimeNanos },
            sleeper = { ms ->
                sleptMillis.add(ms)
                fakeTimeNanos += ms * 1_000_000L
            },
        )

        limiter.acquire(500)
        limiter.acquire(300)

        assertEquals(1, sleptMillis.size)
        assertEquals(500L, sleptMillis[0])
    }

    private fun item(
        id: String,
        status: DownloadStatus,
        createdAt: Long,
        scheduledAt: Long? = null,
    ) = QueuedDownload(
        id = id,
        url = "https://example.com/$id",
        targetPath = "/tmp/$id",
        fileName = id,
        status = status,
        createdAtEpochMs = createdAt,
        scheduledAtEpochMs = scheduledAt,
    )
}

