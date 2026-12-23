package code.bot.bdm.settings

import android.content.Context
import code.bot.bdm.core.download.DownloadDefaults
import code.bot.bdm.core.download.QueueSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

class AppSettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    suspend fun update(newSettings: AppSettings) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putString(KEY_FOLDER_URI, newSettings.downloadFolderUri)
            .putInt(KEY_CONNECTIONS, newSettings.connectionsPerDownload)
            .putInt(KEY_MAX_ACTIVE, newSettings.maxActiveDownloads)
            .putInt(KEY_MAX_AUTO_RETRIES, newSettings.maxAutoRetries)
            .putBoolean(KEY_WIFI_ONLY, newSettings.wifiOnly)
            .putLong(KEY_SPEED_LIMIT, newSettings.speedLimitBytesPerSec)
            .putString(KEY_THEME_MODE, newSettings.themeMode.name)
            .putString(KEY_THEME_PALETTE, newSettings.themePalette.name)
            .putBoolean(KEY_DYNAMIC_COLOR, newSettings.dynamicColor)
            .putBoolean(KEY_ADBLOCK_ENABLED, newSettings.adblockEnabled)
            .putBoolean(KEY_CLIPBOARD_ENABLED, newSettings.clipboardDetectionEnabled)
            .putBoolean(KEY_HAS_PROMPTED_FOLDER, newSettings.hasPromptedFolder)
            .apply()
        _settings.value = newSettings
    }

    private fun readFromPrefs(): AppSettings {
        val theme = prefs.getString(KEY_THEME_MODE, AppThemeMode.DARK.name)
            ?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
            ?: AppThemeMode.DARK
        val palette = prefs.getString(KEY_THEME_PALETTE, ThemePalette.NOIR.name)
            ?.let { runCatching { ThemePalette.valueOf(it) }.getOrNull() }
            ?: ThemePalette.NOIR

        return AppSettings(
            downloadFolderUri = prefs.getString(KEY_FOLDER_URI, "").orEmpty(),
            connectionsPerDownload = prefs.getInt(KEY_CONNECTIONS, DownloadDefaults.DEFAULT_CONNECTIONS)
                .coerceIn(DownloadDefaults.MIN_CONNECTIONS, DownloadDefaults.MAX_CONNECTIONS),
            maxActiveDownloads = prefs.getInt(KEY_MAX_ACTIVE, QueueSettings.DEFAULT_MAX_ACTIVE)
                .coerceIn(QueueSettings.MIN_MAX_ACTIVE, QueueSettings.MAX_MAX_ACTIVE),
            maxAutoRetries = prefs.getInt(KEY_MAX_AUTO_RETRIES, AppSettings.DEFAULT_MAX_AUTO_RETRIES)
                .coerceIn(AppSettings.MIN_AUTO_RETRIES, AppSettings.MAX_AUTO_RETRIES),
            wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false),
            speedLimitBytesPerSec = prefs.getLong(KEY_SPEED_LIMIT, 0L).coerceAtLeast(0L),
            themeMode = theme,
            themePalette = palette,
            dynamicColor = prefs.getBoolean(KEY_DYNAMIC_COLOR, false),
            adblockEnabled = prefs.getBoolean(KEY_ADBLOCK_ENABLED, true),
            clipboardDetectionEnabled = prefs.getBoolean(KEY_CLIPBOARD_ENABLED, true),
            hasPromptedFolder = prefs.getBoolean(KEY_HAS_PROMPTED_FOLDER, false),
        )
    }

    private companion object {
        const val PREFS_NAME = "bdm_app_settings"
        const val KEY_FOLDER_URI = "folder_uri"
        const val KEY_CONNECTIONS = "connections"
        const val KEY_MAX_ACTIVE = "max_active"
        const val KEY_MAX_AUTO_RETRIES = "max_auto_retries"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_SPEED_LIMIT = "speed_limit_bps"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_THEME_PALETTE = "theme_palette"
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_ADBLOCK_ENABLED = "adblock_enabled"
        const val KEY_CLIPBOARD_ENABLED = "clipboard_enabled"
        const val KEY_HAS_PROMPTED_FOLDER = "has_prompted_folder"
    }
}

