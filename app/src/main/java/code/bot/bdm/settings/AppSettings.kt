package code.bot.bdm.settings

import code.bot.bdm.core.download.DownloadDefaults
import code.bot.bdm.core.download.QueueSettings

enum class AppThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class ThemePalette {
    INDIGO,
    TEAL,
    ROSE,
    AMBER,
    FOREST,
    SLATE,
    OCEAN_TEAL,
    NOIR,
}

data class AppSettings(
    val downloadFolderUri: String = "",
    val connectionsPerDownload: Int = DownloadDefaults.DEFAULT_CONNECTIONS,
    val maxActiveDownloads: Int = QueueSettings.DEFAULT_MAX_ACTIVE,
    val maxAutoRetries: Int = DEFAULT_MAX_AUTO_RETRIES,
    val wifiOnly: Boolean = false,
    val speedLimitBytesPerSec: Long = 0L,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val themePalette: ThemePalette = ThemePalette.NOIR,
    val dynamicColor: Boolean = false,
    val adblockEnabled: Boolean = true,
    val clipboardDetectionEnabled: Boolean = true,
    val hasPromptedFolder: Boolean = false,
) {
    fun toQueueSettings(): QueueSettings = QueueSettings(
        maxActiveDownloads = maxActiveDownloads.coerceIn(
            QueueSettings.MIN_MAX_ACTIVE,
            QueueSettings.MAX_MAX_ACTIVE,
        ),
        wifiOnly = wifiOnly,
        speedLimitBytesPerSec = speedLimitBytesPerSec.coerceAtLeast(0L),
    )

    companion object {
        const val MIN_AUTO_RETRIES = 0
        const val MAX_AUTO_RETRIES = 10
        const val DEFAULT_MAX_AUTO_RETRIES = 3
    }
}
object SettingsBackupCodec {
    private const val HEADER = "BDM_BACKUP_V1"

    fun encode(settings: AppSettings): String = buildString {
        appendLine(HEADER)
        appendLine("downloadFolderUri=${settings.downloadFolderUri}")
        appendLine("connectionsPerDownload=${settings.connectionsPerDownload}")
        appendLine("maxActiveDownloads=${settings.maxActiveDownloads}")
        appendLine("maxAutoRetries=${settings.maxAutoRetries}")
        appendLine("wifiOnly=${settings.wifiOnly}")
        appendLine("speedLimitBytesPerSec=${settings.speedLimitBytesPerSec}")
        appendLine("themeMode=${settings.themeMode.name}")
        appendLine("themePalette=${settings.themePalette.name}")
        appendLine("dynamicColor=${settings.dynamicColor}")
        appendLine("adblockEnabled=${settings.adblockEnabled}")
        appendLine("clipboardDetectionEnabled=${settings.clipboardDetectionEnabled}")
        appendLine("hasPromptedFolder=${settings.hasPromptedFolder}")
    }

    fun decode(raw: String): AppSettings? {
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty() || lines.first() != HEADER) return null

        val map = mutableMapOf<String, String>()
        for (line in lines.drop(1)) {
            val idx = line.indexOf('=')
            if (idx <= 0) continue
            map[line.substring(0, idx)] = line.substring(idx + 1)
        }

        val themeMode = map["themeMode"]
            ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.DARK

        val themePalette = map["themePalette"]
            ?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
            ?: ThemePalette.NOIR

        val connections = map["connectionsPerDownload"]?.toIntOrNull()
            ?.coerceIn(DownloadDefaults.MIN_CONNECTIONS, DownloadDefaults.MAX_CONNECTIONS)
            ?: DownloadDefaults.DEFAULT_CONNECTIONS

        val maxActive = map["maxActiveDownloads"]?.toIntOrNull()
            ?.coerceIn(QueueSettings.MIN_MAX_ACTIVE, QueueSettings.MAX_MAX_ACTIVE)
            ?: QueueSettings.DEFAULT_MAX_ACTIVE

        val maxAutoRetries = map["maxAutoRetries"]?.toIntOrNull()
            ?.coerceIn(AppSettings.MIN_AUTO_RETRIES, AppSettings.MAX_AUTO_RETRIES)
            ?: AppSettings.DEFAULT_MAX_AUTO_RETRIES

        val speedLimit = map["speedLimitBytesPerSec"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

        return AppSettings(
            downloadFolderUri = map["downloadFolderUri"].orEmpty(),
            connectionsPerDownload = connections,
            maxActiveDownloads = maxActive,
            maxAutoRetries = maxAutoRetries,
            wifiOnly = map["wifiOnly"]?.toBooleanStrictOrNull() ?: false,
            speedLimitBytesPerSec = speedLimit,
            themeMode = themeMode,
            themePalette = themePalette,
            dynamicColor = map["dynamicColor"]?.toBooleanStrictOrNull() ?: false,
            adblockEnabled = map["adblockEnabled"]?.toBooleanStrictOrNull() ?: true,
            clipboardDetectionEnabled = map["clipboardDetectionEnabled"]?.toBooleanStrictOrNull() ?: true,
            hasPromptedFolder = map["hasPromptedFolder"]?.toBooleanStrictOrNull() ?: false,
        )
    }
}

object ClipboardLinkDetector {
    private val urlRegex = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)

    fun extractHttpUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = urlRegex.find(rawText) ?: return null
        return match.value.trimEnd('.', ',', ';', ')', ']')
    }
}

object FolderPathFormatter {
    fun toDisplayPath(rawPathOrUri: String, defaultLabel: String): String {
        if (rawPathOrUri.isBlank()) return defaultLabel
        if (!rawPathOrUri.startsWith("content://")) return rawPathOrUri

        val treeIndex = rawPathOrUri.indexOf("/tree/")
        if (treeIndex == -1) return defaultLabel

        val encodedDocId = rawPathOrUri.substring(treeIndex + 6).substringBefore('?')
        val decodedDocId = try {
            java.net.URLDecoder.decode(encodedDocId, Charsets.UTF_8.name())
        } catch (_: Exception) {
            return defaultLabel
        }

        val colonIdx = decodedDocId.indexOf(':')
        if (colonIdx == -1) return decodedDocId

        val volume = decodedDocId.substring(0, colonIdx)
        val relative = decodedDocId.substring(colonIdx + 1).trimStart('/')
        val rootLabel = if (volume.equals("primary", ignoreCase = true)) {
            "Internal storage"
        } else {
            "Storage ($volume)"
        }
        return if (relative.isEmpty()) rootLabel else "$rootLabel/$relative"
    }
}

