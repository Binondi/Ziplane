package code.bot.bdm

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import code.bot.bdm.core.download.MediaPolicy
import code.bot.bdm.download.AddDownloadDialog
import code.bot.bdm.download.DownloadCoordinator
import code.bot.bdm.download.PendingDownloadInfo
import code.bot.bdm.feature.browser.BrowserScreen
import code.bot.bdm.settings.AppSettingsStore
import code.bot.bdm.settings.AppThemeMode
import code.bot.bdm.settings.FolderPathFormatter
import code.bot.bdm.ui.theme.BDMTheme
import kotlinx.coroutines.launch
import java.io.File
class BrowserActivity : ComponentActivity() {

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
            } catch (s: SecurityException) {
                s.printStackTrace()
            }
            lifecycleScope.launch {
                val updated = settingsStore.settings.value.copy(
                    downloadFolderUri = uri.toString(),
                    hasPromptedFolder = true,
                )
                settingsStore.update(updated)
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
        enableEdgeToEdge()
        settingsStore = AppSettingsStore(this)
        coordinator = DownloadCoordinator.getInstance(this)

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
                BrowserScreen(
                    adblockEnabled = appSettings.adblockEnabled,
                    onAdblockEnabledChange = { enabled ->
                        scope.launch { settingsStore.update(appSettings.copy(adblockEnabled = enabled)) }
                    },
                    onReturnToDownloads = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                            }
                        )
                        finish()
                    },
                    onOpenSettings = {
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                                putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_SETTINGS)
                            }
                        )
                        finish()
                    },
                    onExitBrowser = { finish() },
                    onDownloadIntercepted = { req ->
                        if (!MediaPolicy.isYouTubeUrl(req.url)) {
                            val dir = defaultDownloadsDir()
                            pendingDownload = PendingDownloadInfo(
                                url = req.url,
                                suggestedFileName = req.fileName,
                                sizeBytes = req.contentLength,
                                headers = req.toRequestHeaders(),
                                savePathDisplay = FolderPathFormatter.toDisplayPath(
                                    appSettings.downloadFolderUri,
                                    dir.absolutePath,
                                ),
                                defaultConnections = appSettings.connectionsPerDownload,
                                defaultWifiOnly = appSettings.wifiOnly,
                            )
                        }
                    },
                )

                pendingDownload?.let { info ->
                    if (!appSettings.hasPromptedFolder && appSettings.downloadFolderUri.isBlank()) {
                        @OptIn(ExperimentalMaterial3Api::class)
                        ModalBottomSheet(
                            onDismissRequest = { pendingDownload = null },
                            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
                            dragHandle = {
                                Box(
                                    modifier = Modifier
                                        .padding(vertical = 10.dp)
                                        .width(36.dp)
                                        .height(2.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant),
                                )
                            },
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp)
                                    .padding(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.first_folder_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.first_folder_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            scope.launch {
                                                settingsStore.update(appSettings.copy(hasPromptedFolder = true))
                                            }
                                        },
                                    ) {
                                        Text(stringResource(R.string.first_folder_skip))
                                    }
                                    Button(
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier.weight(1f),
                                        onClick = { folderPickerLauncher.launch(downloadsInitialUri()) },
                                    ) {
                                        Text(stringResource(R.string.first_folder_choose))
                                    }
                                }
                            }
                        }
                    } else {
                        AddDownloadDialog(
                            info = info,
                            storageProbeDir = defaultDownloadsDir(),
                            onPickFolder = { folderPickerLauncher.launch(downloadsInitialUri()) },
                            onDismiss = { pendingDownload = null },
                            onConfirm = { url, fileName, connections, wifiOnly, startNow ->
                                pendingDownload = null
                                scope.launch {
                                    coordinator.updateSettings(appSettings.toQueueSettings().copy(wifiOnly = wifiOnly))
                                    val item = coordinator.enqueue(
                                        url = url,
                                        targetDirectory = defaultDownloadsDir(),
                                        suggestedFileName = fileName,
                                        connections = connections,
                                        headers = info.headers,
                                    )
                                    if (!startNow) {
                                        coordinator.pauseDownload(item.id)
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    private fun downloadsInitialUri(): Uri =
        DocumentsContract.buildDocumentUri(
            "com.android.externalstorage.documents",
            "primary:",
        )

    private fun defaultDownloadsDir(): File {
        return getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(filesDir, "downloads")
    }
}

