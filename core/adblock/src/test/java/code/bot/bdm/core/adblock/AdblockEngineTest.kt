package code.bot.bdm.core.adblock

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AdblockEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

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
    fun blocksDomainSubdomainAndUrlRulesAndRespectsExceptions() = runTest {
        val engine = AdblockEngine()
        val raw = """
            ! Comment line
            [Adblock Plus 2.0]
            example.com##.cosmetic-banner
            ||ads.example.com^
            ||tracker.net^
            @@||good.ads.example.com^
            /banner/*_ad.js
            ||metrics.org^${'$'}third-party
            ||scoped.org^${'$'}domain=news.com|~exempt.news.com
        """.trimIndent()

        engine.loadRules(listOf(raw))

        assertTrue(engine.shouldBlock("https://ads.example.com/script.js", "https://site.com/"))
        assertTrue(engine.shouldBlock("https://sub.ads.example.com/pixel.gif", "https://site.com/"))
        assertFalse(engine.shouldBlock("https://good.ads.example.com/script.js", "https://site.com/"))
        assertTrue(engine.shouldBlock("https://site.com/banner/header_ad.js", "https://site.com/"))

        // Third-party rule
        assertTrue(engine.shouldBlock("https://metrics.org/collect", "https://other.com/page"))
        assertFalse(engine.shouldBlock("https://metrics.org/collect", "https://metrics.org/home"))

        // Domain scoped rule.
        assertTrue(engine.shouldBlock("https://scoped.org/x", "https://news.com/article"))
        assertFalse(engine.shouldBlock("https://scoped.org/x", "https://exempt.news.com/article"))
        assertFalse(engine.shouldBlock("https://scoped.org/x", "https://other.com/"))

        assertEquals(5L, engine.blockedCount.value)
        engine.resetBlockedCount()
        assertEquals(0L, engine.blockedCount.value)
    }

    @Test
    fun perSiteAllowlistDisablesBlockingForSite() = runTest {
        val engine = AdblockEngine()
        engine.loadRules(listOf("||ads.example.com^"))

        assertTrue(engine.toggleSiteAllowed("trusted.org"))
        assertFalse(engine.shouldBlock("https://ads.example.com/a.js", "https://trusted.org/page"))
        assertFalse(engine.shouldBlock("https://ads.example.com/a.js", "https://sub.trusted.org/page"))
        assertTrue(engine.shouldBlock("https://ads.example.com/a.js", "https://untrusted.org/page"))

        assertFalse(engine.toggleSiteAllowed("trusted.org"))
        assertTrue(engine.shouldBlock("https://ads.example.com/a.js", "https://trusted.org/page"))
    }

    @Test
    fun navigationGuardBlocksUnwantedPopupsAndRedirects() = runTest {
        val engine = AdblockEngine()
        engine.loadRules(listOf("||popup-ad.example^"))

        assertTrue(
            NavigationGuard.shouldBlockPopup(
                targetUrl = "https://example.com/next",
                pageUrl = "https://example.com/",
                isUserGesture = false,
                adblockEngine = engine,
            )
        )
        assertTrue(
            NavigationGuard.shouldBlockPopup(
                targetUrl = "https://popup-ad.example/offer",
                pageUrl = "https://example.com/",
                isUserGesture = true,
                adblockEngine = engine,
            )
        )
        assertFalse(
            NavigationGuard.shouldBlockPopup(
                targetUrl = "https://example.com/article",
                pageUrl = "https://example.com/",
                isUserGesture = true,
                adblockEngine = engine,
            )
        )
        assertTrue(
            NavigationGuard.shouldBlockRedirect(
                targetUrl = "javascript:alert(1)",
                sourceUrl = "https://example.com/",
                adblockEngine = engine,
            )
        )
        assertTrue(
            NavigationGuard.shouldBlockRedirect(
                targetUrl = "https://popup-ad.example/track",
                sourceUrl = "https://example.com/",
                adblockEngine = engine,
            )
        )
        assertTrue(
            NavigationGuard.shouldBlockPopup(
                targetUrl = "https://lc.ribzubacrche.cfd/cx/3i3MSBXsrbb70EpimlZ8uTqDs8wGbChOjalpGbGhBn2kPWW*xuCI1vdAt0E0aDjV8PYWt1BkXBmfSXZTWJi2QjaPPIHkYn6A17Wd_hp_cFqwBTRoFq",
                pageUrl = "https://example.com/",
                isUserGesture = true,
                adblockEngine = engine,
            )
        )
        assertFalse(
            NavigationGuard.shouldBlockPopup(
                targetUrl = "https://m4ulinks.xyz/number/33297",
                pageUrl = "https://example.com/",
                isUserGesture = true,
                adblockEngine = engine,
            )
        )
    }

    @Test
    fun filterListManagerFetchesCustomListAndCachesToDisk() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("||custom-ad.example^\n||custom-track.example^\n")
        )

        val engine = AdblockEngine()
        val cacheDir = tempFolder.newFolder("adblock_cache")
        val manager = FilterListManager(cacheDir, engine, OkHttpClient())

        BuiltInFilterLists.defaults.forEach { manager.setListEnabled(it.id, false) }

        val custom = manager.addCustomList("Local Test", server.url("/list.txt").toString())
        val result = manager.updateAllLists()

        assertEquals(listOf(custom.id), result.updatedIds)
        assertTrue(result.failedIds.isEmpty())
        assertEquals(2, result.totalRulesLoaded)
        assertTrue(engine.shouldBlock("https://custom-ad.example/banner.png", "https://site.com"))

        val engine2 = AdblockEngine()
        val manager2 = FilterListManager(cacheDir, engine2, OkHttpClient())
        BuiltInFilterLists.defaults.forEach { manager2.setListEnabled(it.id, false) }
        manager2.addCustomList("Local Test", server.url("/list.txt").toString())
        assertEquals(2, manager.loadCachedLists())

        assertTrue(manager.removeCustomList(custom.id))
    }

    @Test
    fun benchmarkLookupOverhead() = runTest {
        val sb = StringBuilder()
        for (i in 0 until 5_000) {
            sb.appendLine("||ad-domain-$i.example^")
        }
        for (i in 0 until 500) {
            sb.appendLine("/ads/path_$i/*")
        }

        val engine = AdblockEngine()
        val parseStartNs = System.nanoTime()
        val loaded = engine.loadRules(listOf(sb.toString()))
        val parseMs = (System.nanoTime() - parseStartNs) / 1_000_000.0

        val urls = List(10_000) { i ->
            if (i % 4 == 0) {
                "https://ad-domain-${i % 5_000}.example/script.js"
            } else {
                "https://clean-site-$i.org/assets/app.js"
            }
        }

        val lookupStartNs = System.nanoTime()
        var blocked = 0
        for (url in urls) {
            if (engine.shouldBlock(url, "https://publisher.org/page")) {
                blocked++
            }
        }
        val totalLookupMs = (System.nanoTime() - lookupStartNs) / 1_000_000.0
        val avgMicros = (totalLookupMs * 1000.0) / urls.size

        println(
            "ADBLOCK_BENCHMARK rules=$loaded parseMs=%.2f totalLookupMs=%.2f avgMicrosPerRequest=%.2f blocked=$blocked"
                .format(parseMs, totalLookupMs, avgMicros)
        )

        assertEquals(5_500, loaded)
        assertTrue(blocked > 0)
        assertTrue("Expected fast lookup overhead (< 500 us/req), got $avgMicros", avgMicros < 500.0)
    }
}

