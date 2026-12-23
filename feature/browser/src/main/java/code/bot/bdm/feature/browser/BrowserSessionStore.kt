package code.bot.bdm.feature.browser

import android.content.Context
import java.net.URLDecoder
import java.net.URLEncoder
import androidx.core.content.edit

class BrowserSessionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): BrowserState {
        val searchEngine = prefs.getString(KEY_SEARCH_ENGINE, SearchEngine.DUCKDUCKGO.name)
            ?.let { runCatching { SearchEngine.valueOf(it) }.getOrNull() }
            ?: SearchEngine.DUCKDUCKGO

        val tabs = prefs.getString(KEY_TABS, null)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.mapNotNull(::decodeTab)
            ?.toList()
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(BrowserTab(url = searchEngine.homeUrl))

        val savedActive = prefs.getInt(KEY_ACTIVE_INDEX, 0).coerceIn(0, tabs.lastIndex)

        val bookmarks = prefs.getString(KEY_BOOKMARKS, null)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.mapNotNull(::decodeBookmark)
            ?.toList()
            .orEmpty()

        val history = prefs.getString(KEY_HISTORY, null)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.mapNotNull(::decodeHistory)
            ?.toList()
            .orEmpty()

        return BrowserState(
            tabs = tabs,
            activeTabIndex = savedActive,
            searchEngine = searchEngine,
            bookmarks = bookmarks,
            history = history,
        )
    }

    fun save(state: BrowserState) {
        val publicTabs = state.tabs.filterNot { it.isPrivate }
        val tabsToSave = publicTabs.ifEmpty { listOf(BrowserTab(url = state.searchEngine.homeUrl)) }
        val activeTabId = state.activeTab.takeUnless { it.isPrivate }?.id
        val activeIndex = tabsToSave.indexOfFirst { it.id == activeTabId }.coerceAtLeast(0)

        prefs.edit {
            putString(KEY_SEARCH_ENGINE, state.searchEngine.name)
                .putInt(KEY_ACTIVE_INDEX, activeIndex)
                .putString(KEY_TABS, tabsToSave.joinToString("\n", transform = ::encodeTab))
                .putString(
                    KEY_BOOKMARKS,
                    state.bookmarks.joinToString("\n", transform = ::encodeBookmark)
                )
                .putString(
                    KEY_HISTORY,
                    state.history.take(200).joinToString("\n", transform = ::encodeHistory)
                )
        }
    }

    private fun encodeTab(tab: BrowserTab): String = listOf(
        enc(tab.id),
        enc(tab.url),
        enc(tab.title),
        tab.isDesktopMode.toString(),
    ).joinToString("\t")

    private fun decodeTab(line: String): BrowserTab? {
        val parts = line.split('\t')
        if (parts.size < 4) return null
        val url = dec(parts[1])
        if (url.isBlank() || !BrowserUrlUtils.isAllowedScheme(url)) return null
        return BrowserTab(
            id = dec(parts[0]).ifBlank { return null },
            url = url,
            title = dec(parts[2]),
            isPrivate = false,
            isDesktopMode = parts[3].toBooleanStrictOrNull() ?: false,
        )
    }

    private fun encodeBookmark(bookmark: Bookmark): String = listOf(
        enc(bookmark.url),
        enc(bookmark.title),
        bookmark.createdAtEpochMs.toString(),
    ).joinToString("\t")

    private fun decodeBookmark(line: String): Bookmark? {
        val parts = line.split('\t')
        if (parts.size < 3) return null
        val url = dec(parts[0])
        if (!BrowserUrlUtils.isAllowedScheme(url)) return null
        return Bookmark(
            url = url,
            title = dec(parts[1]),
            createdAtEpochMs = parts[2].toLongOrNull() ?: 0L,
        )
    }

    private fun encodeHistory(entry: HistoryEntry): String = listOf(
        enc(entry.id),
        enc(entry.url),
        enc(entry.title),
        entry.visitedAtEpochMs.toString(),
    ).joinToString("\t")

    private fun decodeHistory(line: String): HistoryEntry? {
        val parts = line.split('\t')
        if (parts.size < 4) return null
        val url = dec(parts[1])
        if (!BrowserUrlUtils.isAllowedScheme(url)) return null
        return HistoryEntry(
            id = dec(parts[0]).ifBlank { return null },
            url = url,
            title = dec(parts[2]),
            visitedAtEpochMs = parts[3].toLongOrNull() ?: 0L,
        )
    }

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun dec(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())

    private companion object {
        const val PREFS_NAME = "bdm_browser_session"
        const val KEY_SEARCH_ENGINE = "search_engine"
        const val KEY_ACTIVE_INDEX = "active_index"
        const val KEY_TABS = "tabs_tsv"
        const val KEY_BOOKMARKS = "bookmarks_tsv"
        const val KEY_HISTORY = "history_tsv"
    }
}

