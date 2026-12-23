package code.bot.bdm.core.adblock

import java.net.URI
import java.util.Locale
object NavigationGuard {
    private val ALLOWED_SCHEMES = setOf("http", "https")

    fun shouldBlockPopup(
        targetUrl: String,
        pageUrl: String?,
        isUserGesture: Boolean,
        adblockEngine: AdblockEngine,
    ): Boolean {
        if (!hasAllowedScheme(targetUrl)) return true
        if (!isUserGesture) return true
        if (adblockEngine.shouldBlock(targetUrl, pageUrl)) return true
        return false
    }

    fun shouldBlockRedirect(
        targetUrl: String,
        sourceUrl: String?,
        adblockEngine: AdblockEngine,
    ): Boolean {
        if (!hasAllowedScheme(targetUrl)) return true
        if (adblockEngine.shouldBlock(targetUrl, sourceUrl)) return true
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

