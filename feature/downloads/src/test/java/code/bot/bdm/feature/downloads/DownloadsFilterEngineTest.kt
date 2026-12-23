package code.bot.bdm.feature.downloads

import code.bot.bdm.core.download.DownloadStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsFilterEngineTest {

    @Test
    fun classifiesCategoriesByExtension() {
        assertEquals(DownloadCategory.VIDEO, DownloadsFilterEngine.classifyCategory("movie.MP4"))
        assertEquals(DownloadCategory.AUDIO, DownloadsFilterEngine.classifyCategory("track.flac"))
        assertEquals(DownloadCategory.DOCUMENTS, DownloadsFilterEngine.classifyCategory("report.pdf"))
        assertEquals(DownloadCategory.ARCHIVES, DownloadsFilterEngine.classifyCategory("backup.tar.gz"))
        assertEquals(DownloadCategory.APPS, DownloadsFilterEngine.classifyCategory("app-release.apk"))
        assertEquals(DownloadCategory.IMAGES, DownloadsFilterEngine.classifyCategory("photo.webp"))
        assertEquals(DownloadCategory.OTHER, DownloadsFilterEngine.classifyCategory("README"))
    }

    @Test
    fun filtersByTabCategoryAndQuery() {
        val sample = listOf(
            item("1", "vacation.mp4", DownloadStatus.RUNNING, size = 100L, downloaded = 50L, created = 1L),
            item("2", "notes.pdf", DownloadStatus.PAUSED, size = 200L, downloaded = 100L, created = 2L),
            item("3", "trailer.mp4", DownloadStatus.COMPLETED, size = 300L, downloaded = 300L, created = 3L),
            item("4", "broken.zip", DownloadStatus.FAILED, size = 400L, downloaded = 20L, created = 4L),
        )

        val activeVideos = DownloadsFilterEngine.filterAndSort(
            items = sample,
            tab = DownloadTab.ACTIVE,
            category = DownloadCategory.VIDEO,
            query = "vac",
            sortOrder = DownloadSortOrder.NEWEST,
        )
        assertEquals(listOf("1"), activeVideos.map { it.id })

        val doneAll = DownloadsFilterEngine.filterAndSort(
            items = sample,
            tab = DownloadTab.DONE,
            category = DownloadCategory.ALL,
            query = "",
            sortOrder = DownloadSortOrder.OLDEST,
        )
        assertEquals(listOf("3", "4"), doneAll.map { it.id })
    }

    @Test
    fun sortsByAllSupportedOrders() {
        val sample = listOf(
            item("a", "zeta.bin", DownloadStatus.RUNNING, size = 100L, downloaded = 90L, created = 1L),
            item("b", "alpha.bin", DownloadStatus.RUNNING, size = 500L, downloaded = 50L, created = 3L),
            item("c", "mid.bin", DownloadStatus.COMPLETED, size = 200L, downloaded = 200L, created = 2L),
        )

        assertEquals(
            listOf("b", "c", "a"),
            DownloadsFilterEngine.filterAndSort(sample, DownloadTab.ALL, DownloadCategory.ALL, "", DownloadSortOrder.NEWEST)
                .map { it.id },
        )
        assertEquals(
            listOf("a", "c", "b"),
            DownloadsFilterEngine.filterAndSort(sample, DownloadTab.ALL, DownloadCategory.ALL, "", DownloadSortOrder.OLDEST)
                .map { it.id },
        )
        assertEquals(
            listOf("b", "c", "a"),
            DownloadsFilterEngine.filterAndSort(sample, DownloadTab.ALL, DownloadCategory.ALL, "", DownloadSortOrder.NAME_ASC)
                .map { it.id },
        )
        assertEquals(
            listOf("b", "c", "a"),
            DownloadsFilterEngine.filterAndSort(sample, DownloadTab.ALL, DownloadCategory.ALL, "", DownloadSortOrder.SIZE_DESC)
                .map { it.id },
        )
        assertEquals(
            listOf("c", "a", "b"),
            DownloadsFilterEngine.filterAndSort(sample, DownloadTab.ALL, DownloadCategory.ALL, "", DownloadSortOrder.PROGRESS_DESC)
                .map { it.id },
        )
    }

    @Test
    fun filtersAndSorts500ItemsQuickly() {
        val items = List(500) { index ->
            val ext = if (index % 2 == 0) "mp4" else "pdf"
            val status = when (index % 3) {
                0 -> DownloadStatus.RUNNING
                1 -> DownloadStatus.COMPLETED
                else -> DownloadStatus.PAUSED
            }
            item(
                id = "item-$index",
                name = "file_$index.$ext",
                status = status,
                size = (index + 1) * 1024L,
                downloaded = index * 512L,
                created = index.toLong(),
            )
        }

        val startNs = System.nanoTime()
        val result = DownloadsFilterEngine.filterAndSort(
            items = items,
            tab = DownloadTab.ACTIVE,
            category = DownloadCategory.VIDEO,
            query = "file_1",
            sortOrder = DownloadSortOrder.SIZE_DESC,
        )
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Expected matching items", result.isNotEmpty())
        assertTrue("Expected descending size sort", result.zipWithNext().all { (a, b) -> a.totalBytes >= b.totalBytes })
        assertTrue("Expected fast filtering for 500 items, took ${elapsedMs}ms", elapsedMs < 200L)
    }

    @Test
    fun formatsBytesSpeedAndEta() {
        assertEquals("512 B", DownloadsFilterEngine.formatBytes(512L))
        assertEquals("1.0 KB", DownloadsFilterEngine.formatBytes(1024L))
        assertEquals("1.5 MB", DownloadsFilterEngine.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.0 MB/s", DownloadsFilterEngine.formatSpeed(2L * 1024L * 1024L))
        assertEquals("45s", DownloadsFilterEngine.formatEta(45L))
        assertEquals("2m 05s", DownloadsFilterEngine.formatEta(125L))
        assertEquals("1h 01m", DownloadsFilterEngine.formatEta(3661L))
    }

    private fun item(
        id: String,
        name: String,
        status: DownloadStatus,
        size: Long,
        downloaded: Long,
        created: Long,
    ) = DownloadItemUi(
        id = id,
        fileName = name,
        sourceHost = "example.com",
        targetPath = "/downloads/$name",
        status = status,
        downloadedBytes = downloaded,
        totalBytes = size,
        createdAtEpochMs = created,
    )
}

