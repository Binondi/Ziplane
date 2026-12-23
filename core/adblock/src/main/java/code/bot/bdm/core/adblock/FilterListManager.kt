package code.bot.bdm.core.adblock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

data class FilterListSource(
    val id: String,
    val name: String,
    val url: String,
    val license: String,
    val creditUrl: String,
    val enabled: Boolean = true,
    val isCustom: Boolean = false,
)

object BuiltInFilterLists {
    val EASYLIST = FilterListSource(
        id = "easylist",
        name = "EasyList",
        url = "https://easylist.to/easylist/easylist.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
    )

    val EASYPRIVACY = FilterListSource(
        id = "easyprivacy",
        name = "EasyPrivacy",
        url = "https://easylist.to/easylist/easyprivacy.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
    )

    val UBLOCK_FILTERS = FilterListSource(
        id = "ublock_filters",
        name = "uBlock filters",
        url = "https://ublockorigin.github.io/uAssets/filters/filters.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
    )

    val ADGUARD_BASE = FilterListSource(
        id = "adguard_base",
        name = "AdGuard Base filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/2.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
    )

    val PETER_LOWE = FilterListSource(
        id = "peter_lowe",
        name = "Peter Lowe's Ad and tracking server list",
        url = "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=adblockplus&showintro=1&mimetype=plaintext",
        license = "Public / Free to use with credit",
        creditUrl = "https://pgl.yoyo.org/adservers/",
    )

    val ADBLOCK_WARNING_REMOVAL = FilterListSource(
        id = "adblock_warning_removal",
        name = "Adblock Warning Removal List",
        url = "https://easylist-downloads.adblockplus.org/antiadblockfilters.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
    )

    val UBLOCK_UNBREAK = FilterListSource(
        id = "ublock_unbreak",
        name = "uBlock filters – Unbreak",
        url = "https://ublockorigin.github.io/uAssets/filters/unbreak.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
    )

    val ADGUARD_MOBILE = FilterListSource(
        id = "adguard_mobile",
        name = "AdGuard Mobile Ads filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/11.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
    )

    val UBLOCK_BADWARE = FilterListSource(
        id = "ublock_badware",
        name = "uBlock filters – Badware risks",
        url = "https://ublockorigin.github.io/uAssets/filters/badware.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
        enabled = false,
    )

    val UBLOCK_PRIVACY = FilterListSource(
        id = "ublock_privacy",
        name = "uBlock filters – Privacy",
        url = "https://ublockorigin.github.io/uAssets/filters/privacy.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
        enabled = false,
    )

    val UBLOCK_RESOURCE_ABUSE = FilterListSource(
        id = "ublock_resource_abuse",
        name = "uBlock filters – Resource abuse",
        url = "https://ublockorigin.github.io/uAssets/filters/resource-abuse.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
    )

    val ONLINE_MALICIOUS_URL = FilterListSource(
        id = "online_malicious_url",
        name = "Online Malicious URL Blocklist",
        url = "https://malware-filter.gitlab.io/malware-filter/urlhaus-filter-online.txt",
        license = "GPL-3.0 / CC0",
        creditUrl = "https://gitlab.com/malware-filter/urlhaus-filter",
    )

    val ADGUARD_ANNOYANCES = FilterListSource(
        id = "adguard_annoyances",
        name = "AdGuard Annoyances",
        url = "https://filters.adtidy.org/extension/ublock/filters/14.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
    )

    val FANBOY_ANNOYANCE = FilterListSource(
        id = "fanboy_annoyance",
        name = "Fanboy's Annoyance List",
        url = "https://secure.fanboy.co.nz/fanboy-annoyance.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
    )

    val UBLOCK_ANNOYANCES = FilterListSource(
        id = "ublock_annoyances",
        name = "uBlock filters – Annoyances",
        url = "https://ublockorigin.github.io/uAssets/filters/annoyances.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/uBlockOrigin/uAssets",
    )

    val EASYLIST_COOKIE = FilterListSource(
        id = "easylist_cookie",
        name = "EasyList Cookie List",
        url = "https://secure.fanboy.co.nz/fanboy-cookiemonster.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
        enabled = false,
    )

    val ONE_HOSTS_LITE = FilterListSource(
        id = "1hosts_lite",
        name = "1Hosts (Lite)",
        url = "https://o0.pages.dev/Lite/adblock.txt",
        license = "MIT",
        creditUrl = "https://github.com/badmojr/1Hosts",
        enabled = false,
    )

    val FANBOY_INDIAN = FilterListSource(
        id = "fanboy_indian",
        name = "Fanboy's Indian filter",
        url = "https://easylist-downloads.adblockplus.org/indianlist.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
    )

    val ADGUARD_TURKISH = FilterListSource(
        id = "adguard_turkish",
        name = "AdGuard Turkish filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/13.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
        enabled = false,
    )

    val ABPINDO_INDONESIAN = FilterListSource(
        id = "abpindo",
        name = "ABPindo Indonesian filter",
        url = "https://raw.githubusercontent.com/ABPindo/indonesianadblockrules/master/subscriptions/abpindo.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://github.com/ABPindo/indonesianadblockrules",
        enabled = false,
    )

    val ADGUARD_RUSSIAN = FilterListSource(
        id = "adguard_russian",
        name = "AdGuard Russian filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/1.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
        enabled = false,
    )

    val ADGUARD_SPANISH_PORTUGUESE = FilterListSource(
        id = "adguard_es_pt",
        name = "AdGuard Spanish/Portuguese filter",
        url = "https://filters.adtidy.org/extension/ublock/filters/9.txt",
        license = "GPL-3.0",
        creditUrl = "https://github.com/AdguardTeam/AdguardFilters",
        enabled = false,
    )

    val EASYLIST_GERMAN = FilterListSource(
        id = "easylist_german",
        name = "EasyList German filter",
        url = "https://easylist.to/easylistgermany/easylistgermany.txt",
        license = "GPL-3.0+ / CC BY-SA 3.0",
        creditUrl = "https://easylist.to/",
        enabled = false,
    )

    val OISD_ABP_FULL = FilterListSource(
        id = "oisd_full",
        name = "OISD Abp Full",
        url = "https://big.oisd.nl/",
        license = "Public / Free to use",
        creditUrl = "https://oisd.nl/",
        enabled = false,
    )

    val defaults: List<FilterListSource> = listOf(
        EASYLIST,
        EASYPRIVACY,
        UBLOCK_FILTERS,
        ADGUARD_BASE,
        PETER_LOWE,
        ADBLOCK_WARNING_REMOVAL,
        UBLOCK_UNBREAK,
        ADGUARD_MOBILE,
        UBLOCK_BADWARE,
        UBLOCK_PRIVACY,
        UBLOCK_RESOURCE_ABUSE,
        ONLINE_MALICIOUS_URL,
        ADGUARD_ANNOYANCES,
        FANBOY_ANNOYANCE,
        UBLOCK_ANNOYANCES,
        EASYLIST_COOKIE,
        ONE_HOSTS_LITE,
        FANBOY_INDIAN,
        ADGUARD_TURKISH,
        ABPINDO_INDONESIAN,
        ADGUARD_RUSSIAN,
        ADGUARD_SPANISH_PORTUGUESE,
        EASYLIST_GERMAN,
        OISD_ABP_FULL,
    )
}

data class FilterUpdateResult(
    val updatedIds: List<String>,
    val failedIds: Map<String, String>,
    val totalRulesLoaded: Int,
)

class FilterListManager(
    private val cacheDirectory: File,
    private val engine: AdblockEngine,
    private val client: OkHttpClient,
) {
    constructor(cacheDirectory: File, engine: AdblockEngine) : this(
        cacheDirectory = cacheDirectory,
        engine = engine,
        client = OkHttpClient(),
    )

    private val sources = BuiltInFilterLists.defaults.toMutableList()
    private val manualRulesFile: File get() = File(cacheDirectory, "manual_filters.txt")
    var manualFiltersEnabled: Boolean = true

    fun getLists(): List<FilterListSource> = sources.toList()

    fun loadManualFilters(): String =
        if (manualRulesFile.exists()) manualRulesFile.readText(Charsets.UTF_8) else ""

    suspend fun saveManualFilters(rawRules: String): Int = withContext(Dispatchers.IO) {
        if (!cacheDirectory.exists() && !cacheDirectory.mkdirs()) {
            throw IOException("Failed to create adblock cache directory")
        }
        writeAtomic(manualRulesFile, rawRules)
        loadCachedLists()
    }

    fun addCustomList(name: String, url: String): FilterListSource {
        require(name.isNotBlank()) { "Filter list name must not be blank" }
        require(url.startsWith("https://") || url.startsWith("http://")) {
            "Filter list URL must use http:// or https://"
        }
        val custom = FilterListSource(
            id = "custom_${UUID.randomUUID()}",
            name = name.trim(),
            url = url.trim(),
            license = "User-supplied",
            creditUrl = url.trim(),
            enabled = true,
            isCustom = true,
        )
        sources.add(custom)
        return custom
    }

    fun removeCustomList(id: String): Boolean {
        val removed = sources.removeAll { it.id == id && it.isCustom }
        if (removed) {
            val file = listFileFor(id)
            if (file.exists()) file.delete()
        }
        return removed
    }

    fun setListEnabled(id: String, enabled: Boolean) {
        val index = sources.indexOfFirst { it.id == id }
        if (index != -1) {
            sources[index] = sources[index].copy(enabled = enabled)
        }
    }

    suspend fun loadCachedLists(): Int = withContext(Dispatchers.IO) {
        val rawLists = sources
            .filter { it.enabled }
            .mapNotNull { source ->
                val file = listFileFor(source.id)
                if (file.exists()) file.readText(Charsets.UTF_8) else null
            }
            .toMutableList()
        if (manualFiltersEnabled && manualRulesFile.exists()) {
            rawLists.add(manualRulesFile.readText(Charsets.UTF_8))
        }
        engine.loadRules(rawLists)
    }

    suspend fun updateAllLists(): FilterUpdateResult = withContext(Dispatchers.IO) {
        if (!cacheDirectory.exists() && !cacheDirectory.mkdirs()) {
            throw IOException("Failed to create adblock cache directory")
        }

        val updatedIds = mutableListOf<String>()
        val failedIds = mutableMapOf<String, String>()
        val rawLists = mutableListOf<String>()

        for (source in sources.filter { it.enabled }) {
            try {
                val content = fetchListText(source.url)
                writeAtomic(listFileFor(source.id), content)
                rawLists.add(content)
                updatedIds.add(source.id)
            } catch (e: IOException) {
                failedIds[source.id] = e.message ?: "Network error"
                val cached = listFileFor(source.id)
                if (cached.exists()) {
                    rawLists.add(cached.readText(Charsets.UTF_8))
                }
            }
        }

        if (manualFiltersEnabled && manualRulesFile.exists()) {
            rawLists.add(manualRulesFile.readText(Charsets.UTF_8))
        }
        val ruleCount = engine.loadRules(rawLists)
        FilterUpdateResult(
            updatedIds = updatedIds,
            failedIds = failedIds,
            totalRulesLoaded = ruleCount,
        )
    }

    private fun fetchListText(url: String): String {
        val request = Request.Builder().url(url).get().build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty response body")
            return body.string()
        }
    }

    private fun writeAtomic(target: File, content: String) {
        val temp = File(cacheDirectory, "${target.name}.tmp")
        temp.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                temp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    private fun listFileFor(id: String): File {
        val safe = id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(cacheDirectory, "$safe.txt")
    }
}

