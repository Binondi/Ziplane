package code.bot.bdm.download

import android.content.Context
import android.content.Intent
import android.webkit.URLUtil
import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.HttpFileInfoProber
import code.bot.bdm.settings.AppSettings
import code.bot.bdm.settings.ClipboardLinkDetector
import code.bot.bdm.settings.FolderPathFormatter
import java.io.File

object DownloadIntentParser {

    fun extract(
        context: Context,
        intent: Intent?,
        settings: AppSettings,
        defaultDir: File,
    ): PendingDownloadInfo? {
        if (intent == null) return null

        val rawUrl = sequenceOf(
            intent.dataString,
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.let(ClipboardLinkDetector::extractHttpUrl),
            intent.getStringExtra("url")?.let(ClipboardLinkDetector::extractHttpUrl),
            intent.getStringExtra("extra_url")?.let(ClipboardLinkDetector::extractHttpUrl),
            intent.clipData?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(context)
                ?.toString()
                ?.let(ClipboardLinkDetector::extractHttpUrl),
        ).firstOrNull { !it.isNullOrBlank() && (it.startsWith("http://") || it.startsWith("https://")) }
            ?: return null

        val headers = buildMap {
            val referer = intent.getStringExtra("referer")
                ?: intent.getStringExtra("Referer")
                ?: intent.getStringExtra("android.intent.extra.REFERRER_NAME")
            val ua = intent.getStringExtra("user_agent")
                ?: intent.getStringExtra("User-Agent")
                ?: intent.getStringExtra("extra_useragent")
            val cookie = intent.getStringExtra("cookie")
                ?: intent.getStringExtra("Cookie")
                ?: intent.getStringExtra("extra_cookies")
            if (!referer.isNullOrBlank()) put("Referer", referer)
            if (!ua.isNullOrBlank()) put("User-Agent", ua)
            if (!cookie.isNullOrBlank()) put("Cookie", cookie)
        }

        val explicitName = intent.getStringExtra("com.android.extra.filename")
            ?: intent.getStringExtra("filename")
            ?: intent.getStringExtra("file_name")
            ?: intent.getStringExtra("extra_filename")
            ?: intent.getStringExtra(Intent.EXTRA_TITLE)

        val guessed = FileNameSanitizer.sanitize(
            explicitName
                ?: HttpFileInfoProber.extractFileNameFromUrl(rawUrl)
                ?: URLUtil.guessFileName(rawUrl, null, intent.type),
        )

        return PendingDownloadInfo(
            url = rawUrl,
            suggestedFileName = guessed,
            headers = headers,
            savePathDisplay = FolderPathFormatter.toDisplayPath(
                settings.downloadFolderUri,
                defaultDir.absolutePath,
            ),
            defaultConnections = settings.connectionsPerDownload,
            defaultWifiOnly = settings.wifiOnly,
        )
    }
}

