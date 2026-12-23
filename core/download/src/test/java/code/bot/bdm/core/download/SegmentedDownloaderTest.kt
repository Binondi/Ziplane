package code.bot.bdm.core.download

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Collections
import java.util.Random
import java.util.concurrent.TimeUnit

class SegmentedDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var downloader: SegmentedDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        downloader = SegmentedDownloader(
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .build()
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun default8ConnectionsProducesByteIdenticalFile() = runTest {
        val source = randomBytes(size = 512 * 1024 + 137, seed = 42L)
        server.dispatcher = rangeAwareDispatcher(source, etag = "\"v1\"")

        val target = File(tempFolder.root, "default8.bin")
        val progressDir = tempFolder.newFolder("progress_default8")
        val store = FileSegmentProgressStore(progressDir)

        val result = downloader.download(
            request = DownloadRequest(
                url = server.url("/file.bin").toString(),
                targetFile = target,
            ),
            progressStore = store,
        )

        assertTrue("Expected segmented mode", result.usedSegmentedMode)
        assertTrue("Expected at least 8 segments used", result.segmentsUsed >= 8)
        assertEquals(source.size.toLong(), result.totalBytes)
        assertArrayEquals(source, target.readBytes())
        assertNull("Progress should be cleared after completion", store.load(target.absolutePath))
    }

    @Test
    fun oneConnectionProducesByteIdenticalFile() = runTest {
        val source = randomBytes(size = 128 * 1024 + 19, seed = 7L)
        server.dispatcher = rangeAwareDispatcher(source)

        val target = File(tempFolder.root, "single.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/single.bin").toString(),
                targetFile = target,
                connections = 1,
            )
        )

        assertFalse(result.usedSegmentedMode)
        assertEquals(1, result.segmentsUsed)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun sixteenConnectionsProducesByteIdenticalFile() = runTest {
        val source = randomBytes(size = 1024 * 1024 + 333, seed = 99L)
        server.dispatcher = rangeAwareDispatcher(source)

        val target = File(tempFolder.root, "conn16.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/big.bin").toString(),
                targetFile = target,
                connections = 16,
            )
        )

        assertTrue(result.usedSegmentedMode)
        assertTrue("Expected at least 16 segments used", result.segmentsUsed >= 16)
        assertArrayEquals(source, target.readBytes())
    }

    @Test(expected = IllegalArgumentException::class)
    fun zeroConnectionsIsRejected() {
        DownloadRequest(
            url = server.url("/a").toString(),
            targetFile = File(tempFolder.root, "a.bin"),
            connections = 0,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun seventeenConnectionsIsRejected() {
        DownloadRequest(
            url = server.url("/a").toString(),
            targetFile = File(tempFolder.root, "a.bin"),
            connections = 17,
        )
    }

    @Test
    fun finishedWorkerSplitsLargestRemainingSegment() = runTest {
        val source = randomBytes(size = 256 * 1024, seed = 123L)
        val requestedRanges = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                }
                val rangeHeader = request.getHeader("Range")
                if (rangeHeader != null) {
                    requestedRanges.add(rangeHeader)
                    val (start, end) = parseRange(rangeHeader, source.size)
                    val slice = source.copyOfRange(start, end + 1)
                    val response = MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                        .addHeader("Content-Length", slice.size.toString())
                        .setBody(Buffer().write(slice))
                    // Throttle the first segment so the other worker finishes early and steals half of it.
                    if (start == 0) {
                        response.throttleBody(4 * 1024, 25, TimeUnit.MILLISECONDS)
                    }
                    return response
                }
                return MockResponse().setResponseCode(400)
            }
        }

        val target = File(tempFolder.root, "steal.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/steal.bin").toString(),
                targetFile = target,
                connections = 2,
                minSplitBytes = 16 * 1024L,
                bufferSizeBytes = 4 * 1024,
            )
        )

        assertTrue(result.usedSegmentedMode)
        assertTrue("Expected dynamic splitCount > 0, was ${result.splitCount}", result.splitCount > 0)
        assertTrue("Expected > 2 segments after stealing, was ${result.segmentsUsed}", result.segmentsUsed > 2)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun usesSegmentedDownloadWhenHeadOmitsAcceptRangesButRangeGetSucceeds() = runTest {
        val source = randomBytes(size = 256 * 1024 + 9, seed = 606L)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    // Simulate CDN rejecting HEAD (405 Method Not Allowed).
                    return MockResponse().setResponseCode(405)
                }
                val rangeHeader = request.getHeader("Range") ?: return MockResponse().setResponseCode(400)
                val (start, end) = parseRange(rangeHeader, source.size)
                val slice = source.copyOfRange(start, end + 1)
                return MockResponse()
                    .setResponseCode(206)
                    .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                    .addHeader("Content-Length", slice.size.toString())
                    .setBody(Buffer().write(slice))
            }
        }

        val target = File(tempFolder.root, "head405_segmented.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/head405.bin").toString(),
                targetFile = target,
                connections = 8,
            )
        )

        assertTrue("Expected segmented mode via Range bytes=0-0 fallback probe", result.usedSegmentedMode)
        assertTrue("Expected >= 8 segments used", result.segmentsUsed >= 8)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun fallsBackToSingleConnectionWhenAcceptRangesMissing() = runTest {
        val source = randomBytes(size = 200 * 1024 + 11, seed = 55L)
        val rangeHeadersSeen = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                request.getHeader("Range")?.let { rangeHeadersSeen.add(it) }
                return when (request.method) {
                    "HEAD" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Length", source.size.toString())
                    "GET" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Length", source.size.toString())
                        .setBody(Buffer().write(source))
                    else -> MockResponse().setResponseCode(405)
                }
            }
        }

        val target = File(tempFolder.root, "no_ranges.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/no-ranges.bin").toString(),
                targetFile = target,
                connections = 8,
            )
        )

        assertFalse(result.usedSegmentedMode)
        assertEquals(1, result.segmentsUsed)
        assertTrue(
            "Expected only the 1-byte Range probe header, got $rangeHeadersSeen",
            rangeHeadersSeen.all { it == "bytes=0-0" },
        )
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun fallsBackToSingleConnectionWhenContentLengthUnavailable() = runTest {
        val source = randomBytes(size = 150 * 1024 + 5, seed = 77L)
        val rangeHeadersSeen = Collections.synchronizedList(mutableListOf<String>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                request.getHeader("Range")?.let { rangeHeadersSeen.add(it) }
                return when (request.method) {
                    "HEAD" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                    "GET" -> MockResponse()
                        .setResponseCode(200)
                        .setChunkedBody(Buffer().write(source), 8 * 1024)
                    else -> MockResponse().setResponseCode(405)
                }
            }
        }

        val target = File(tempFolder.root, "chunked.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/chunked.bin").toString(),
                targetFile = target,
                connections = 8,
            )
        )

        assertFalse(result.usedSegmentedMode)
        assertEquals(1, result.segmentsUsed)
        assertTrue(
            "Expected only the 1-byte Range probe header, got $rangeHeadersSeen",
            rangeHeadersSeen.all { it == "bytes=0-0" },
        )
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun fallsBackToSingleConnectionWhenServerReturns200ForRangeRequest() = runTest {
        val source = randomBytes(size = 96 * 1024 + 3, seed = 88L)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.method) {
                    "HEAD" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                    "GET" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Length", source.size.toString())
                        .setBody(Buffer().write(source))
                    else -> MockResponse().setResponseCode(405)
                }
            }
        }

        val target = File(tempFolder.root, "ignored_range.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/ignored.bin").toString(),
                targetFile = target,
                connections = 4,
            )
        )

        assertFalse(result.usedSegmentedMode)
        assertEquals(1, result.segmentsUsed)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun resumesFromSavedSegmentProgressWithoutRedownloadingCompletedSegments() = runTest {
        val source = randomBytes(size = 160 * 1024, seed = 2026L)
        val requestedRanges = Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                        .addHeader("ETag", "\"resume-v1\"")
                }
                val rangeHeader = request.getHeader("Range") ?: return MockResponse().setResponseCode(400)
                val (start, end) = parseRange(rangeHeader, source.size)
                requestedRanges.add(start to end)
                val slice = source.copyOfRange(start, end + 1)
                return MockResponse()
                    .setResponseCode(206)
                    .addHeader("Accept-Ranges", "bytes")
                    .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                    .addHeader("Content-Length", slice.size.toString())
                    .setBody(Buffer().write(slice))
            }
        }

        val target = File(tempFolder.root, "resume.bin")
        val partialBytes = ByteArray(source.size)
        System.arraycopy(source, 0, partialBytes, 0, 40 * 1024)

        System.arraycopy(source, 40 * 1024, partialBytes, 40 * 1024, 20 * 1024)
        target.writeBytes(partialBytes)

        val store = FileSegmentProgressStore(tempFolder.newFolder("resume_store"))
        store.save(
            target.absolutePath,
            SavedDownloadState(
                totalBytes = source.size.toLong(),
                etag = "\"resume-v1\"",
                lastModified = null,
                segments = listOf(
                    SegmentState(index = 0, start = 0L, end = 40L * 1024L - 1L, downloaded = 40L * 1024L),
                    SegmentState(index = 1, start = 40L * 1024L, end = 80L * 1024L - 1L, downloaded = 20L * 1024L),
                    SegmentState(index = 2, start = 80L * 1024L, end = 120L * 1024L - 1L, downloaded = 0L),
                    SegmentState(index = 3, start = 120L * 1024L, end = 160L * 1024L - 1L, downloaded = 0L),
                ),
            ),
        )

        val result = downloader.download(
            request = DownloadRequest(
                url = server.url("/resume.bin").toString(),
                targetFile = target,
                connections = 4,
            ),
            progressStore = store,
        )

        assertTrue(result.usedSegmentedMode)
        assertArrayEquals(source, target.readBytes())
        assertTrue(
            "Completed segment 0 should not be re-requested, got $requestedRanges",
            requestedRanges.none { (start, _) -> start < 40 * 1024 }
        )
        assertTrue(
            "Partial segment 1 should resume at 60 KiB, got $requestedRanges",
            requestedRanges.any { (start, _) -> start == 60 * 1024 }
        )
        assertNull(store.load(target.absolutePath))
    }

    @Test
    fun retriesTransient403OnSegmentAndCompletesByteIdentically() = runTest {
        val source = randomBytes(size = 256 * 1024 + 13, seed = 314L)
        val failedOnce = java.util.concurrent.atomic.AtomicBoolean(false)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                }
                val rangeHeader = request.getHeader("Range")
                    ?: return MockResponse().setResponseCode(400)
                val (start, end) = parseRange(rangeHeader, source.size)
                // Simulate a CDN rate-limit 403 on a middle segment once.
                if (start > source.size / 2 && failedOnce.compareAndSet(false, true)) {
                    return MockResponse().setResponseCode(403)
                }
                val slice = source.copyOfRange(start, end + 1)
                return MockResponse()
                    .setResponseCode(206)
                    .addHeader("Accept-Ranges", "bytes")
                    .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                    .addHeader("Content-Length", slice.size.toString())
                    .setBody(Buffer().write(slice))
            }
        }

        val target = File(tempFolder.root, "retry403.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/retry403.bin").toString(),
                targetFile = target,
                connections = 8,
            )
        )

        assertTrue("Expected transient 403 to have been triggered", failedOnce.get())
        assertTrue(result.usedSegmentedMode)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun fallsBackToSingleConnectionOnPersistent403ForRangeRequests() = runTest {
        val source = randomBytes(size = 128 * 1024 + 5, seed = 271L)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                }
                val rangeHeader = request.getHeader("Range")
                if (rangeHeader != null) {
                    return MockResponse().setResponseCode(403)
                }
                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Length", source.size.toString())
                    .setBody(Buffer().write(source))
            }
        }

        val target = File(tempFolder.root, "fallback403.bin")
        val result = downloader.download(
            DownloadRequest(
                url = server.url("/fallback403.bin").toString(),
                targetFile = target,
                connections = 4,
            )
        )

        assertFalse("Should fall back to single connection on persistent 403", result.usedSegmentedMode)
        assertEquals(1, result.segmentsUsed)
        assertArrayEquals(source, target.readBytes())
    }

    @Test
    fun progressStoreRoundTripsAndClears() = runTest {
        val store = FileSegmentProgressStore(tempFolder.newFolder("store_test"))
        val key = "sample/file.zip"
        val expected = SavedDownloadState(
            totalBytes = 1000L,
            etag = "\"abc\"",
            lastModified = "Mon, 01 Jan 2026 00:00:00 GMT",
            segments = listOf(
                SegmentState(0, 0L, 499L, 250L),
                SegmentState(1, 500L, 999L, 100L),
            ),
        )

        store.save(key, expected)
        val loaded = store.load(key)
        assertNotNull(loaded)
        assertEquals(expected, loaded)

        store.clear(key)
        assertNull(store.load(key))
    }

    @Test
    fun fileNameSanitizerBlocksPathTraversal() {
        assertEquals("secret.txt", FileNameSanitizer.sanitize("../../etc/secret.txt"))
        assertEquals("file.zip", FileNameSanitizer.sanitize("..\\..\\dir\\file.zip"))
        assertEquals("download", FileNameSanitizer.sanitize("   "))
        assertEquals("download", FileNameSanitizer.sanitize(null))
        assertEquals("a_b_c.bin", FileNameSanitizer.sanitize("a:b*c.bin"))
    }

    private fun rangeAwareDispatcher(source: ByteArray, etag: String? = null): Dispatcher =
        object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    val response = MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", source.size.toString())
                    if (etag != null) response.addHeader("ETag", etag)
                    return response
                }
                val rangeHeader = request.getHeader("Range")
                if (rangeHeader != null) {
                    val (start, end) = parseRange(rangeHeader, source.size)
                    val slice = source.copyOfRange(start, end + 1)
                    val response = MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/${source.size}")
                        .addHeader("Content-Length", slice.size.toString())
                        .setBody(Buffer().write(slice))
                    if (etag != null) response.addHeader("ETag", etag)
                    return response
                }
                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Length", source.size.toString())
                    .setBody(Buffer().write(source))
            }
        }

    private fun parseRange(header: String, totalSize: Int): Pair<Int, Int> {
        val spec = header.removePrefix("bytes=").trim()
        val parts = spec.split('-')
        val start = parts[0].toInt()
        val end = if (parts.size > 1 && parts[1].isNotEmpty()) {
            minOf(parts[1].toInt(), totalSize - 1)
        } else {
            totalSize - 1
        }
        return start to end
    }

    private fun randomBytes(size: Int, seed: Long): ByteArray {
        val bytes = ByteArray(size)
        Random(seed).nextBytes(bytes)
        return bytes
    }
}

