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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Collections
import java.util.Random

class HlsParserAndDownloaderTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private lateinit var downloader: HlsDownloader

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        downloader = HlsDownloader(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun parsesMasterPlaylistVariantsSortedByBandwidth() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360
            low/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080
            high/prog.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720
            mid/prog.m3u8
        """.trimIndent()

        val parsed = HlsParser.parse("https://cdn.example/video/master.m3u8", master) as HlsPlaylist.Master
        assertFalse(parsed.hasEncryptedKey)
        assertEquals(3, parsed.variants.size)
        assertEquals("1080p", parsed.variants[0].qualityLabel)
        assertEquals("https://cdn.example/video/high/prog.m3u8", parsed.variants[0].url)
        assertEquals("720p", parsed.variants[1].qualityLabel)
        assertEquals("360p", parsed.variants[2].qualityLabel)
    }

    @Test
    fun detectsEncryptedMediaPlaylistAndAllowsMethodNone() {
        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.example/key"
            #EXTINF:4.0,
            seg0.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val parsedEnc = HlsParser.parse("https://cdn.example/enc.m3u8", encrypted) as HlsPlaylist.Media
        assertTrue(parsedEnc.isEncrypted)
        assertEquals("AES-128", parsedEnc.encryptionMethod)

        val unencrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=NONE
            #EXTINF:4.0,
            seg0.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        val parsedClear = HlsParser.parse("https://cdn.example/clear.m3u8", unencrypted) as HlsPlaylist.Media
        assertFalse(parsedClear.isEncrypted)
        assertTrue(parsedClear.isVod)
    }

    @Test
    fun downloadsUnencryptedHlsInParallelAndMergesByteIdentically() = runTest {
        val initData = randomBytes(1024, seed = 1L)
        val seg0 = randomBytes(32 * 1024, seed = 2L)
        val seg1 = randomBytes(28 * 1024 + 7, seed = 3L)
        val seg2 = randomBytes(16 * 1024 + 3, seed = 4L)

        val expectedMerged = ByteArrayOutputStream().apply {
            write(initData)
            write(seg0)
            write(seg1)
            write(seg2)
        }.toByteArray()

        val mediaPlaylist = """
            #EXTM3U
            #EXT-X-MAP:URI="init.mp4"
            #EXTINF:2.0,
            seg0.m4s
            #EXTINF:2.0,
            seg1.m4s
            #EXTINF:2.0,
            seg2.m4s
            #EXT-X-ENDLIST
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/media.m3u8" -> MockResponse().setResponseCode(200).setBody(mediaPlaylist)
                    "/init.mp4" -> MockResponse().setResponseCode(200).setBody(Buffer().write(initData))
                    "/seg0.m4s" -> MockResponse().setResponseCode(200).setBody(Buffer().write(seg0))
                    "/seg1.m4s" -> MockResponse().setResponseCode(200).setBody(Buffer().write(seg1))
                    "/seg2.m4s" -> MockResponse().setResponseCode(200).setBody(Buffer().write(seg2))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val outputFile = File(tempFolder.root, "merged.mp4")
        val workDir = tempFolder.newFolder("hls_work")

        val result = downloader.download(
            playlistUrl = server.url("/media.m3u8").toString(),
            outputFile = outputFile,
            workDir = workDir,
            connections = 4,
        )

        assertEquals(3, result.totalSegments)
        assertEquals(expectedMerged.size.toLong(), result.totalBytes)
        assertArrayEquals(expectedMerged, outputFile.readBytes())
        assertFalse("Temp workDir should be cleaned up on success", workDir.exists())
    }

    @Test
    fun resumesHlsDownloadWithoutRedownloadingCompletedSegments() = runTest {
        val seg0 = randomBytes(1024, seed = 10L)
        val seg1 = randomBytes(1024, seed = 11L)
        val requestedPaths = Collections.synchronizedList(mutableListOf<String>())

        val mediaPlaylist = """
            #EXTM3U
            #EXTINF:2.0,
            seg0.ts
            #EXTINF:2.0,
            seg1.ts
            #EXT-X-ENDLIST
        """.trimIndent()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requestedPaths.add(request.path.orEmpty())
                return when (request.path) {
                    "/resume.m3u8" -> MockResponse().setResponseCode(200).setBody(mediaPlaylist)
                    "/seg0.ts" -> MockResponse().setResponseCode(200).setBody(Buffer().write(seg0))
                    "/seg1.ts" -> MockResponse().setResponseCode(200).setBody(Buffer().write(seg1))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val workDir = tempFolder.newFolder("hls_resume")
        File(workDir, "seg_000000.seg").writeBytes(seg0)

        val outputFile = File(tempFolder.root, "resumed.ts")
        downloader.download(
            playlistUrl = server.url("/resume.m3u8").toString(),
            outputFile = outputFile,
            workDir = workDir,
            connections = 2,
        )

        assertFalse("seg0.ts should not be re-requested", "/seg0.ts" in requestedPaths)
        assertTrue("seg1.ts should be downloaded", "/seg1.ts" in requestedPaths)
        assertArrayEquals(seg0 + seg1, outputFile.readBytes())
    }

    @Test(expected = UnsupportedMediaException::class)
    fun refusesEncryptedHlsStream() = runTest {
        val encrypted = """
            #EXTM3U
            #EXT-X-KEY:METHOD=SAMPLE-AES,URI="skd://license"
            #EXTINF:2.0,
            seg0.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(encrypted))

        downloader.download(
            playlistUrl = server.url("/drm.m3u8").toString(),
            outputFile = File(tempFolder.root, "out.ts"),
            workDir = tempFolder.newFolder("drm_work"),
        )
    }

    @Test(expected = UnsupportedMediaException::class)
    fun refusesYouTubeUrls() = runTest {
        downloader.download(
            playlistUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            outputFile = File(tempFolder.root, "yt.mp4"),
            workDir = tempFolder.newFolder("yt_work"),
        )
    }

    private fun randomBytes(size: Int, seed: Long): ByteArray {
        val bytes = ByteArray(size)
        Random(seed).nextBytes(bytes)
        return bytes
    }
}

