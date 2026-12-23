package code.bot.bdm.core.adblock

import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream

object AdblockWebViewHelper {
    private val EMPTY_BYTES = ByteArray(0)

    fun maybeBlockRequest(
        engine: AdblockEngine,
        requestUrl: String,
        pageUrl: String?,
    ): WebResourceResponse? {
        return if (engine.shouldBlock(requestUrl, pageUrl)) {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                ByteArrayInputStream(EMPTY_BYTES),
            )
        } else {
            null
        }
    }
}

