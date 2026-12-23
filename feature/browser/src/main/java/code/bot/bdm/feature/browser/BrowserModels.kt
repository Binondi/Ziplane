package code.bot.bdm.feature.browser

import code.bot.bdm.core.download.FileNameSanitizer
import java.net.URI
import java.net.URLEncoder
import java.util.UUID

enum class SearchEngine(
    val homeUrl: String,
    private val searchUrlPrefix: String,
) {
    DUCKDUCKGO(
        homeUrl = "https://duckduckgo.com/",
        searchUrlPrefix = "https://duckduckgo.com/?q=",
    ),
    STARTPAGE(
        homeUrl = "https://www.startpage.com/",
        searchUrlPrefix = "https://www.startpage.com/sp/search?query=",
    ),
    BRAVE(
        homeUrl = "https://search.brave.com/",
        searchUrlPrefix = "https://search.brave.com/search?q=",
    ),
    MOJEEK(
        homeUrl = "https://www.mojeek.com/",
        searchUrlPrefix = "https://www.mojeek.com/search?q=",
    ),
    ;

    fun buildSearchUrl(query: String): String {
        val encoded = URLEncoder.encode(query.trim(), Charsets.UTF_8.name())
        return "$searchUrlPrefix$encoded"
    }
}

data class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
    val url: String = "",
    val title: String = "",
    val isPrivate: Boolean = false,
    val isDesktopMode: Boolean = false,
    val progress: Int = 0,
    val isLoading: Boolean = false,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val parentTabId: String? = null,
)

data class Bookmark(
    val url: String,
    val title: String,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
)

data class HistoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val visitedAtEpochMs: Long = System.currentTimeMillis(),
)

data class BrowserDownloadRequest(
    val url: String,
    val fileName: String,
    val mimeType: String?,
    val contentLength: Long,
    val cookies: String?,
    val userAgent: String?,
    val referer: String?,
    val isPrivateTab: Boolean,
) {
    fun toRequestHeaders(): Map<String, String> = buildMap {
        if (!cookies.isNullOrBlank()) put("Cookie", cookies)
        if (!userAgent.isNullOrBlank()) put("User-Agent", userAgent)
        if (!referer.isNullOrBlank()) put("Referer", referer)
    }

    companion object {
        fun create(
            url: String,
            suggestedFileName: String?,
            mimeType: String?,
            contentLength: Long,
            cookies: String?,
            userAgent: String?,
            referer: String?,
            isPrivateTab: Boolean,
        ): BrowserDownloadRequest = BrowserDownloadRequest(
            url = url,
            fileName = FileNameSanitizer.sanitize(suggestedFileName),
            mimeType = mimeType,
            contentLength = contentLength,
            cookies = cookies?.takeIf { it.isNotBlank() },
            userAgent = userAgent?.takeIf { it.isNotBlank() },
            referer = referer?.takeIf { it.isNotBlank() && BrowserUrlUtils.isAllowedScheme(it) },
            isPrivateTab = isPrivateTab,
        )
    }
}

object BrowserUrlUtils {
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val SCHEME_PREFIX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val HOST_LIKE = Regex("^[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)+(:\\d+)?(/.*)?$")

    const val DESKTOP_USER_AGENT =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun resolveInput(rawInput: String, searchEngine: SearchEngine): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return searchEngine.homeUrl

        if (SCHEME_PREFIX.containsMatchIn(trimmed)) {
            return if (isAllowedScheme(trimmed)) trimmed else searchEngine.buildSearchUrl(trimmed)
        }

        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("content:")) {
            return searchEngine.buildSearchUrl(trimmed)
        }

        return if (!trimmed.contains(' ') && HOST_LIKE.matches(trimmed)) {
            "https://$trimmed"
        } else {
            searchEngine.buildSearchUrl(trimmed)
        }
    }

    fun isAllowedScheme(url: String): Boolean {
        return try {
            val scheme = URI(url.trim()).scheme?.lowercase() ?: return false
            scheme in ALLOWED_SCHEMES
        } catch (_: Exception) {
            false
        }
    }
}

data class BrowserState(
    val tabs: List<BrowserTab> = listOf(BrowserTab(url = SearchEngine.DUCKDUCKGO.homeUrl)),
    val activeTabIndex: Int = 0,
    val searchEngine: SearchEngine = SearchEngine.DUCKDUCKGO,
    val bookmarks: List<Bookmark> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
) {
    val activeTab: BrowserTab
        get() = tabs.getOrElse(activeTabIndex) { tabs.first() }
}

object BrowserStateManager {

    fun openTab(
        state: BrowserState,
        url: String = state.searchEngine.homeUrl,
        isPrivate: Boolean = false,
        parentTabId: String? = null,
    ): BrowserState {
        val newTab = BrowserTab(url = url, isPrivate = isPrivate, parentTabId = parentTabId)
        val newTabs = state.tabs + newTab
        return state.copy(
            tabs = newTabs,
            activeTabIndex = newTabs.lastIndex,
        )
    }

    fun selectTab(state: BrowserState, index: Int): BrowserState {
        if (index !in state.tabs.indices) return state
        return state.copy(activeTabIndex = index)
    }

    fun closeTab(state: BrowserState, tabId: String): Pair<BrowserState, Boolean> {
        val idx = state.tabs.indexOfFirst { it.id == tabId }
        if (idx == -1) return state to false

        val closingTab = state.tabs[idx]
        val remaining = state.tabs.filterNot { it.id == tabId }
        val closedLastPrivateTab = closingTab.isPrivate && remaining.none { it.isPrivate }

        if (remaining.isEmpty()) {
            val fallback = BrowserTab(url = state.searchEngine.homeUrl)
            return state.copy(tabs = listOf(fallback), activeTabIndex = 0) to closedLastPrivateTab
        }

        val parentIndex = closingTab.parentTabId?.let { parentId ->
            remaining.indexOfFirst { it.id == parentId }
        }?.takeIf { it >= 0 }

        val newActiveIndex = when {
            idx == state.activeTabIndex && parentIndex != null -> parentIndex
            idx < state.activeTabIndex -> state.activeTabIndex - 1
            state.activeTabIndex >= remaining.size -> remaining.lastIndex
            else -> state.activeTabIndex
        }
        return state.copy(tabs = remaining, activeTabIndex = newActiveIndex) to closedLastPrivateTab
    }

    fun updateTab(state: BrowserState, tabId: String, transform: (BrowserTab) -> BrowserTab): BrowserState {
        val updated = state.tabs.map { tab ->
            if (tab.id == tabId) transform(tab) else tab
        }
        return state.copy(tabs = updated)
    }

    fun toggleBookmark(state: BrowserState, url: String, title: String): BrowserState {
        if (!BrowserUrlUtils.isAllowedScheme(url)) return state
        val exists = state.bookmarks.any { it.url == url }
        val updated = if (exists) {
            state.bookmarks.filterNot { it.url == url }
        } else {
            listOf(Bookmark(url = url, title = title.ifBlank { url })) + state.bookmarks
        }
        return state.copy(bookmarks = updated)
    }

    fun removeBookmark(state: BrowserState, url: String): BrowserState =
        state.copy(bookmarks = state.bookmarks.filterNot { it.url == url })

    fun recordHistory(state: BrowserState, tab: BrowserTab, url: String, title: String): BrowserState {
        if (tab.isPrivate || !BrowserUrlUtils.isAllowedScheme(url)) return state
        val entry = HistoryEntry(url = url, title = title.ifBlank { url })
        val deduped = state.history.filterNot { it.url == url }
        return state.copy(history = (listOf(entry) + deduped).take(MAX_HISTORY_ENTRIES))
    }

    fun clearHistory(state: BrowserState): BrowserState = state.copy(history = emptyList())

    private const val MAX_HISTORY_ENTRIES = 200
}

