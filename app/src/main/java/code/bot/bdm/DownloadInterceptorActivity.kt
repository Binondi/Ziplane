package code.bot.bdm

import android.content.Intent
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import code.bot.bdm.core.download.MediaPolicy
import code.bot.bdm.download.AddDownloadDialog
import code.bot.bdm.download.DownloadCoordinator
import code.bot.bdm.download.DownloadIntentParser
import code.bot.bdm.download.PendingDownloadInfo
import code.bot.bdm.settings.AppSettingsStore
import code.bot.bdm.settings.AppThemeMode
import code.bot.bdm.settings.FolderPathFormatter
import code.bot.bdm.ui.theme.BDMTheme
import kotlinx.coroutines.launch
import java.io.File

class DownloadInterceptorActivity : ComponentActivity() {

    private lateinit var settingsStore: AppSettingsStore
    private lateinit var coordinator: DownloadCoordinator
    private var pendingDownload by mutableStateOf<PendingDownloadInfo?>(null)

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (se: SecurityException) {
                se.printStackTrace()
            }
            lifecycleScope.launch {
                val updated = settingsStore.settings.value.copy(downloadFolderUri = uri.toString())
                settingsStore.update(updated)
                coordinator.setPreferredFolderUri(uri.toString())
                pendingDownload = pendingDownload?.copy(
                    savePathDisplay = FolderPathFormatter.toDisplayPath(
                        uri.toString(),
                        defaultDownloadsDir().absolutePath,
                    ),
                )
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsStore = AppSettingsStore(this)
        coordinator = DownloadCoordinator.getInstance(this)
        coordinator.setPreferredFolderUri(settingsStore.settings.value.downloadFolderUri)

        val info = DownloadIntentParser.extract(
            context = this,
            intent = intent,
            settings = settingsStore.settings.value,
            defaultDir = defaultDownloadsDir(),
        )
        if (info == null || MediaPolicy.isYouTubeUrl(info.url)) {
            finish()
            return
        }
        pendingDownload = info

        setContent {
            val appSettings by settingsStore.settings.collectAsStateWithLifecycle()
            val darkTheme = when (appSettings.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }
            val scope = rememberCoroutineScope()

            BDMTheme(
                darkTheme = darkTheme,
                dynamicColor = appSettings.dynamicColor,
                palette = appSettings.themePalette,
            ) {
                val currentInfo = pendingDownload
                if (currentInfo != null) {
                    AddDownloadDialog(
                        info = currentInfo,
                        storageProbeDir = defaultDownloadsDir(),
                        onPickFolder = { folderPickerLauncher.launch(null) },
                        onDismiss = { finish() },
                        onConfirm = { url, fileName, connections, wifiOnly, startNow ->
                            pendingDownload = null
                            scope.launch {
                                coordinator.updateSettings(
                                    appSettings.toQueueSettings().copy(wifiOnly = wifiOnly),
                                )
                                val item = coordinator.enqueue(
                                    url = url,
                                    targetDirectory = defaultDownloadsDir(),
                                    suggestedFileName = fileName,
                                    connections = connections,
                                    headers = currentInfo.headers,
                                )
                                if (!startNow) {
                                    coordinator.pauseDownload(item.id)
                                }
                                finish()
                            }
                        },
                    )
                }
            }
        }
    }

    private fun defaultDownloadsDir(): File {
        return getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(filesDir, "downloads")
    }
}

