package code.bot.bdm.feature.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaDetectorTest {

    @Test
    fun detectsVideoAudioAndHlsFromExtensionsAndMimeTypes() {
        val video = MediaDetector.detect(
            url = "https://cdn.example/clips/sample_1080p.mp4",
            contentLengthBytes = 10L * 1024L * 1024L,
        )
        assertNotNull(video)
        assertEquals(MediaType.VIDEO, video?.type)
        assertEquals("1080p", video?.qualityLabel)
        assertTrue(video?.isSupported == true)

        val audio = MediaDetector.detect(
            url = "https://cdn.example/stream/track",
            mimeType = "audio/mpeg; charset=utf-8",
        )
        assertNotNull(audio)
        assertEquals(MediaType.AUDIO, audio?.type)
        assertTrue(audio?.isSupported == true)

        val hls = MediaDetector.detect(
            url = "https://cdn.example/live/master.m3u8",
            mimeType = "application/vnd.apple.mpegurl",
        )
        assertNotNull(hls)
        assertEquals(MediaType.HLS_STREAM, hls?.type)
        assertEquals("HLS", hls?.qualityLabel)
        assertTrue(hls?.isSupported == true)

        assertNull(MediaDetector.detect("https://cdn.example/app.js", "application/javascript"))
    }

    @Test
    fun marksYouTubeAndDrmAsUnsupported() {
        val yt = MediaDetector.detect("https://www.youtube.com/watch.mp4")
        assertNotNull(yt)
        assertEquals(MediaSupportStatus.UNSUPPORTED_YOUTUBE, yt?.supportStatus)
        assertFalse(yt?.isSupported == true)

        val dash = MediaDetector.detect("https://cdn.example/video/manifest.mpd")
        assertNotNull(dash)
        assertEquals(MediaSupportStatus.UNSUPPORTED_ENCRYPTED, dash?.supportStatus)
        assertFalse(dash?.isSupported == true)

        val encHls = MediaDetector.detect("https://cdn.example/video/enc.m3u8", isEncryptedHint = true)
        assertNotNull(encHls)
        assertEquals(MediaSupportStatus.UNSUPPORTED_ENCRYPTED, encHls?.supportStatus)
        assertFalse(encHls?.isSupported == true)
    }

    @Test
    fun deduplicatesAndMergesMetadata() {
        val first = MediaDetector.detect("https://cdn.example/video.mp4")!!
        val second = MediaDetector.detect(
            url = "https://cdn.example/video.mp4",
            mimeType = "video/mp4",
            contentLengthBytes = 5_000_000L,
        )!!

        val list = MediaDetector.addDetectedItem(listOf(first), second)
        assertEquals(1, list.size)
        assertEquals(5_000_000L, list[0].sizeBytes)
        assertEquals("video/mp4", list[0].mimeType)
    }
}

