package code.bot.bdm.feature.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserUrlUtilsTest {

    @Test
    fun resolvesUrlsAndSearchQueries() {
        assertEquals(
            "https://example.com/path",
            BrowserUrlUtils.resolveInput("https://example.com/path", SearchEngine.DUCKDUCKGO),
        )
        assertEquals(
            "https://example.org",
            BrowserUrlUtils.resolveInput("example.org", SearchEngine.DUCKDUCKGO),
        )
        assertEquals(
            "https://duckduckgo.com/?q=android+download+manager",
            BrowserUrlUtils.resolveInput("android download manager", SearchEngine.DUCKDUCKGO),
        )
        assertEquals(
            "https://search.brave.com/search?q=kotlin",
            BrowserUrlUtils.resolveInput("kotlin", SearchEngine.BRAVE),
        )
    }

    @Test
    fun allowsOnlyHttpAndHttpsSchemes() {
        assertTrue(BrowserUrlUtils.isAllowedScheme("https://example.com"))
        assertTrue(BrowserUrlUtils.isAllowedScheme("http://example.com/file.zip"))
        assertFalse(BrowserUrlUtils.isAllowedScheme("file:///etc/passwd"))
        assertFalse(BrowserUrlUtils.isAllowedScheme("content://media/external/file/1"))
        assertFalse(BrowserUrlUtils.isAllowedScheme("javascript:alert(1)"))
        assertFalse(BrowserUrlUtils.isAllowedScheme("data:text/html,hi"))
    }

    @Test
    fun downloadRequestBuildsSanitizedHeadersAndBlocksUnsafeReferer() {
        val req = BrowserDownloadRequest.create(
            url = "https://example.com/archive.zip",
            suggestedFileName = "../../evil.zip",
            mimeType = "application/zip",
            contentLength = 1024L,
            cookies = "session=abc",
            userAgent = "CustomUA/1.0",
            referer = "file:///local/page.html",
            isPrivateTab = true,
        )

        assertEquals("evil.zip", req.fileName)
        assertNull("Unsafe referer should be dropped", req.referer)
        assertEquals(
            mapOf(
                "Cookie" to "session=abc",
                "User-Agent" to "CustomUA/1.0",
            ),
            req.toRequestHeaders(),
        )
    }

    @Test
    fun privateTabDoesNotRecordHistoryAndSignalsLastPrivateClose() {
        var state = BrowserState()
        state = BrowserStateManager.openTab(state, url = "https://private.example", isPrivate = true)
        val privateTab = state.activeTab

        state = BrowserStateManager.recordHistory(state, privateTab, "https://private.example/secret", "Secret")
        assertTrue("Private tab must not add history", state.history.isEmpty())

        val (afterClose, closedLastPrivate) = BrowserStateManager.closeTab(state, privateTab.id)
        assertTrue("Closing the only private tab should signal cleanup", closedLastPrivate)
        assertEquals(1, afterClose.tabs.size)
        assertFalse(afterClose.activeTab.isPrivate)
    }

    @Test
    fun normalTabRecordsHistoryAndBookmarksToggle() {
        var state = BrowserState()
        val tab = state.activeTab

        state = BrowserStateManager.recordHistory(state, tab, "https://example.com", "Example")
        assertEquals(1, state.history.size)

        state = BrowserStateManager.toggleBookmark(state, "https://example.com", "Example")
        assertEquals(1, state.bookmarks.size)

        state = BrowserStateManager.toggleBookmark(state, "https://example.com", "Example")
        assertTrue(state.bookmarks.isEmpty())
    }
}

