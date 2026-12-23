package code.bot.bdm.core.adblock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
class AdblockEngine {

    @Volatile
    private var ruleSet: CompiledRuleSet = CompiledRuleSet.EMPTY

    @Volatile
    private var allowedSites: Set<String> = emptySet()

    private val counter = AtomicLong(0L)
    private val _blockedCount = MutableStateFlow(0L)
    val blockedCount: StateFlow<Long> = _blockedCount.asStateFlow()

    val ruleCount: Int
        get() = ruleSet.totalRuleCount

    suspend fun loadRules(rawLists: List<String>): Int = withContext(Dispatchers.Default) {
        val compiled = AdblockRuleParser.parse(rawLists)
        ruleSet = compiled
        compiled.totalRuleCount
    }

    fun setAllowedSites(sites: Set<String>) {
        allowedSites = sites.map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun toggleSiteAllowed(host: String): Boolean {
        val normalized = host.trim().lowercase(Locale.ROOT)
        if (normalized.isEmpty()) return false
        val current = allowedSites
        return if (normalized in current) {
            allowedSites = current - normalized
            false
        } else {
            allowedSites = current + normalized
            true
        }
    }

    fun isSiteAllowed(pageHost: String?): Boolean {
        if (pageHost.isNullOrBlank()) return false
        val normalized = pageHost.lowercase(Locale.ROOT)
        return AdblockRuleParser.matchesAnyDomain(normalized, allowedSites)
    }

    fun resetBlockedCount() {
        counter.set(0L)
        _blockedCount.value = 0L
    }
    fun shouldBlock(requestUrl: String, pageUrl: String? = null): Boolean {
        val currentRules = ruleSet
        if (currentRules.totalRuleCount == 0) return false

        val requestHost = extractHost(requestUrl) ?: return false
        val pageHost = pageUrl?.let(::extractHost)
        if (isSiteAllowed(pageHost)) return false

        val normalizedUrl = requestUrl.lowercase(Locale.ROOT)
        if (AdblockRuleParser.matchesAnyDomain(requestHost, currentRules.exceptionDomains)) {
            return false
        }
        for (rule in currentRules.exceptionPatternRules) {
            if (rule.matches(normalizedUrl, requestHost, pageHost)) {
                return false
            }
        }

        if (AdblockRuleParser.matchesAnyDomain(requestHost, currentRules.blockDomains)) {
            incrementBlockedCount()
            return true
        }

        for (rule in currentRules.blockPatternRules) {
            if (rule.matches(normalizedUrl, requestHost, pageHost)) {
                incrementBlockedCount()
                return true
            }
        }

        return false
    }

    private fun incrementBlockedCount() {
        val updated = counter.incrementAndGet()
        _blockedCount.value = updated
    }

    private fun extractHost(url: String): String? = try {
        URI(url).host?.lowercase(Locale.ROOT)
    } catch (_: Exception) {
        null
    }
}

