package code.bot.bdm.core.adblock

import java.net.URI
import java.util.Locale
object NavigationGuard {
    private val ALLOWED_SCHEMES = setOf("http", "https")
    private val SUSPICIOUS_AD_TLDS = setOf(
        "cfd", "sbs", "cyou", "buzz", "click", "icu", "rest", "quest", "bond",
        "gq", "ml", "cf", "tk", "ga",
    )
    private val SUSPICIOUS_REDIRECT_PREFIXES = listOf("/cx/", "/afu.php", "/pop/", "/clk/", "/redirect/")

    fun shouldBlockPopup(
        targetUrl: String,
        pageUrl: String?,
        isUserGesture: Boolean,
        adblockEngine: AdblockEngine,
    ): Boolean {
        if (!hasAllowedScheme(targetUrl)) return true
        if (!isUserGesture) return true
        if (adblockEngine.shouldBlock(targetUrl, pageUrl)) return true
        if (isSuspiciousAdPopup(targetUrl)) return true
        return false
    }

    fun shouldBlockRedirect(
        targetUrl: String,
        sourceUrl: String?,
        adblockEngine: AdblockEngine,
    ): Boolean {
        if (!hasAllowedScheme(targetUrl)) return true
        if (adblockEngine.shouldBlock(targetUrl, sourceUrl)) return true
        if (isSuspiciousAdPopup(targetUrl)) return true
        return false
    }

    fun isSuspiciousAdPopup(url: String): Boolean {
        val uri = try {
            URI(url.trim())
        } catch (_: Exception) {
            return false
        }
        val host = uri.host?.lowercase(Locale.ROOT) ?: return false
        val tld = host.substringAfterLast('.', missingDelimiterValue = "")
        val path = uri.rawPath.orEmpty()
        val lowerPath = path.lowercase(Locale.ROOT)

        if (tld in SUSPICIOUS_AD_TLDS) {
            if (SUSPICIOUS_REDIRECT_PREFIXES.any { lowerPath.startsWith(it) || lowerPath.contains(it) }) {
                return true
            }
            if (hasHighEntropyToken(path, minLength = 28)) return true
        }
        return hasHighEntropyToken(path, minLength = 56)
    }

    private fun hasHighEntropyToken(path: String, minLength: Int): Boolean {
        for (segment in path.split('/')) {
            if (segment.length < minLength) continue
            val hasUpper = segment.any { it.isUpperCase() }
            val hasLower = segment.any { it.isLowerCase() }
            val hasDigit = segment.any { it.isDigit() }
            val hasJunk = segment.any { it == '*' || it == '_' }
            val categories = listOf(hasUpper, hasLower, hasDigit, hasJunk).count { it }
            if (categories >= 3) return true
        }
        return false
    }

    private fun hasAllowedScheme(url: String): Boolean {
        return try {
            val scheme = URI(url.trim()).scheme?.lowercase(Locale.ROOT) ?: return false
            scheme in ALLOWED_SCHEMES
        } catch (_: Exception) {
            false
        }
    }
}

