package code.bot.bdm.core.download

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpFileInfoProberTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun parsesContentDispositionVariants() {
        assertEquals(
            "Movies4u.Foo.Avengers-Doomsday.2026.480p.mkv",
            HttpFileInfoProber.parseContentDispositionFileName(
                """attachment; filename="Movies4u.Foo.Avengers-Doomsday.2026.480p.mkv"""",
            ),
        )
        assertEquals(
            "My Video File (1080p).mkv",
            HttpFileInfoProber.parseContentDispositionFileName(
                """attachment; filename="fallback.bin"; filename*=UTF-8''My%20Video%20File%20%281080p%29.mkv""",
            ),
        )
        assertEquals(
            "archive.zip",
            HttpFileInfoProber.parseContentDispositionFileName("attachment; filename=../../archive.zip"),
        )
    }

    @Test
    fun probesRealFileNameAndSizeViaRangeGetFallback() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.method) {
                    "HEAD" -> MockResponse().setResponseCode(405)
                    "GET" -> MockResponse()
                        .setResponseCode(206)
                        .addHeader(
                            "Content-Disposition",
                            """attachment; filename="Full.Movie.Title.2026.1080p.mkv"""",
                        )
                        .addHeader("Content-Type", "video/x-matroska")
                        .addHeader("Content-Range", "bytes 0-0/672466320")
                        .setBody("x")
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }

        val info = HttpFileInfoProber(OkHttpClient()).probe(server.url("/api/file/abc123?download").toString())
        assertNotNull(info)
        assertEquals("Full.Movie.Title.2026.1080p.mkv", info?.fileName)
        assertEquals(672466320L, info?.sizeBytes)
        assertEquals("video/x-matroska", info?.mimeType)
        assertTrue(info?.supportsResume == true)
    }

    @Test
    fun extractsFullMultiDotFileNameFromUrlPath() {
        val url = "https://gfs206n189.userstorage.mega.co.nz/dl/token123/Killer.2026.480p.WEB-DL.Hindi-Telugu.ESub.x264-HDHub4u.Ag-w0p1w.mkv"
        assertEquals(
            "Killer.2026.480p.WEB-DL.Hindi-Telugu.ESub.x264-HDHub4u.Ag-w0p1w.mkv",
            HttpFileInfoProber.extractFileNameFromUrl(url),
        )
    }
}

