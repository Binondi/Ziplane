package code.bot.bdm

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebStorage
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.MediaPolicy
import code.bot.bdm.download.AddDownloadDialog
import code.bot.bdm.download.DownloadCoordinator
import code.bot.bdm.download.DownloadIntentParser
import code.bot.bdm.download.PendingDownloadInfo
import code.bot.bdm.feature.downloads.DownloadItemUi
import code.bot.bdm.feature.downloads.DownloadsCallbacks
import code.bot.bdm.feature.downloads.DownloadsFilterEngine
import code.bot.bdm.feature.downloads.DownloadsScreen
import code.bot.bdm.settings.AdblockFiltersScreen
import code.bot.bdm.settings.AppSettingsStore
import code.bot.bdm.settings.AppThemeMode
import code.bot.bdm.settings.FolderPathFormatter
import code.bot.bdm.settings.SettingsBackupCodec
import code.bot.bdm.settings.SettingsScreen
import code.bot.bdm.ui.theme.BDMTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class AppTab {
    DOWNLOADS,
    SETTINGS,
}

private data class PendingLinkPrompt(
    val url: String,
    val fromShare: Boolean,
)

class MainActivity : ComponentActivity() {

    private lateinit var settingsStore: AppSettingsStore
    private lateinit var coordinator: DownloadCoordinator

    private var lastClipboardUrl: String? = null
    private var pendingLinkPrompt by mutableStateOf<PendingLinkPrompt?>(null)
    private var pendingDownload by mutableStateOf<PendingDownloadInfo?>(null)
    private var showManualAddDialog by mutableStateOf(false)
    private var showAdblockFilters by mutableStateOf(false)
    private var requestedTab by mutableStateOf<AppTab?>(null)
    private var settingsStatusMessage by mutableStateOf<String?>(null)

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->

    }

    private val folderPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            } catch (_: SecurityException) { }
            lifecycleScope.launch {
                settingsStore.update(
                    settingsStore.settings.value.copy(
                        downloadFolderUri = uri.toString(),
                        hasPromptedFolder = true,
                    ),
                )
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

    private val exportBackupLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try {
                        val content = SettingsBackupCodec.encode(settingsStore.settings.value)
                        contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        } != null
                    } catch (_: Exception) {
                        false
                    }
                }
                settingsStatusMessage = getString(if (ok) R.string.settings_backup_export_success else R.string.settings_backup_failed)
            }
        }
    }

    private val importBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            lifecycleScope.launch {
                val restored = withContext(Dispatchers.IO) {
                    try {
                        contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                            SettingsBackupCodec.decode(it.readText())
                        }
                    } catch (_: Exception) {
                        null
                    }
                }
                if (restored != null) {
                    settingsStore.update(restored)
                    coordinator.updateSettings(restored.toQueueSettings())
                    settingsStatusMessage = getString(R.string.settings_backup_import_success)
                } else {
                    settingsStatusMessage = getString(R.string.settings_backup_failed)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settingsStore = AppSettingsStore(this)
        coordinator = DownloadCoordinator.getInstance(this)
        coordinator.setPreferredFolderUri(settingsStore.settings.value.downloadFolderUri)
        coordinator.setMaxAutoRetries(settingsStore.settings.value.maxAutoRetries)
        lifecycleScope.launch { coordinator.ensureInitialized() }
        if (intent?.getStringExtra(EXTRA_INITIAL_TAB) == TAB_SETTINGS) {
            requestedTab = AppTab.SETTINGS
        }
        requestNotificationPermissionIfNeeded()
        handleIncomingShareIntent(intent)

        setContent {
            val appSettings by settingsStore.settings.collectAsStateWithLifecycle()
            val darkTheme = when (appSettings.themeMode) {
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
            }

            BDMTheme(
                darkTheme = darkTheme,
                dynamicColor = appSettings.dynamicColor,
                palette = appSettings.themePalette,
            ) {
                val scope = rememberCoroutineScope()
                var currentTab by rememberSaveable { mutableStateOf(requestedTab ?: AppTab.DOWNLOADS) }
                var isDownloadsSelectionMode by remember { mutableStateOf(false) }
                var clearSelectionSignal by remember { mutableStateOf(0) }
                BackHandler(
                    enabled = showAdblockFilters ||
                        (currentTab == AppTab.DOWNLOADS && isDownloadsSelectionMode) ||
                        currentTab != AppTab.DOWNLOADS,
                ) {
                    when {
                        showAdblockFilters -> showAdblockFilters = false
                        currentTab == AppTab.DOWNLOADS && isDownloadsSelectionMode -> clearSelectionSignal++
                        currentTab != AppTab.DOWNLOADS -> currentTab = AppTab.DOWNLOADS
                    }
                }
                androidx.compose.runtime.LaunchedEffect(requestedTab) {
                    requestedTab?.let {
                        currentTab = it
                        requestedTab = null
                    }
                }
                val queueItems by coordinator.items.collectAsStateWithLifecycle()
                val segmentsMap by coordinator.segmentSnapshots.collectAsStateWithLifecycle()
                val speedsMap by coordinator.speedById.collectAsStateWithLifecycle()
                val avgSpeedsMap by coordinator.avgSpeedById.collectAsStateWithLifecycle()
                var errorMessage by remember { mutableStateOf<String?>(null) }

                val uiItems = remember(queueItems, segmentsMap, speedsMap, avgSpeedsMap, appSettings.downloadFolderUri) {
                    queueItems.map { item ->
                        DownloadItemUi(
                            id = item.id,
                            fileName = item.fileName,
                            sourceHost = DownloadsFilterEngine.extractHost(item.url),
                            sourceUrl = item.url,
                            targetPath = item.targetPath,
                            displayPath = FolderPathFormatter.toDisplayPath(
                                appSettings.downloadFolderUri,
                                item.targetPath,
                            ),
                            status = item.status,
                            downloadedBytes = item.downloadedBytes,
                            totalBytes = item.totalBytes,
                            speedBytesPerSec = speedsMap[item.id] ?: 0L,
                            avgSpeedBytesPerSec = avgSpeedsMap[item.id] ?: 0L,
                            connections = item.connections,
                            createdAtEpochMs = item.createdAtEpochMs,
                            errorMessage = item.errorMessage,
                            segments = segmentsMap[item.id].orEmpty(),
                        )
                    }
                }

                val callbacks = remember(coordinator) {
                    DownloadsCallbacks(
                        onOpen = { item ->
                            if (!openDownloadedFile(item.targetPath, item.fileName)) {
                                errorMessage = getString(R.string.download_error_open_failed)
                            }
                        },
                        onShare = { item ->
                            if (!shareDownloadedFile(item.targetPath, item.fileName)) {
                                errorMessage = getString(R.string.download_error_share_failed)
                            }
                        },
                        onRename = { item, newName ->
                            scope.launch {
                                val ok = coordinator.renameDownload(item.id, newName)
                                if (!ok) {
                                    errorMessage = getString(R.string.download_error_rename_failed)
                                }
                            }
                        },
                        onDelete = { ids, deleteFiles ->
                            scope.launch { coordinator.deleteDownloads(ids, deleteFiles) }
                        },
                        onPause = { item -> scope.launch { coordinator.pauseDownload(item.id) } },
                        onResume = { item -> scope.launch { coordinator.resumeDownload(item.id) } },
                        onRedownload = { item -> scope.launch { coordinator.redownload(item.id) } },
                        onRefreshLink = { item, newUrl ->
                            if (MediaPolicy.isYouTubeUrl(newUrl)) {
                                errorMessage = getString(R.string.link_prompt_blocked_youtube)
                            } else {
                                scope.launch { coordinator.refreshDownloadLink(item.id, newUrl) }
                            }
                        },
                        onRefreshLinkInBrowser = {
                            startActivity(Intent(this@MainActivity, BrowserActivity::class.java))
                        },
                        onPauseSelected = { ids ->
                            scope.launch { for (id in ids) coordinator.pauseDownload(id) }
                        },
                        onResumeSelected = { ids ->
                            scope.launch { for (id in ids) coordinator.resumeDownload(id) }
                        },
                        onCancelSelected = { ids ->
                            scope.launch { for (id in ids) coordinator.cancelDownload(id) }
                        },
                        onDismissError = { errorMessage = null },
                    )
                }

                AnimatedContent(
                    targetState = showAdblockFilters,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { if (targetState) it / 8 else -it / 8 })
                            .togetherWith(fadeOut(tween(150)))
                    },
                    label = "root_screen_transition",
                ) { showingFilters ->
                if (showingFilters) {
                    AdblockFiltersScreen(onBack = { showAdblockFilters = false })
                } else Scaffold(
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    bottomBar = {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            androidx.compose.foundation.layout.Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding(),
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(60.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val downloadsSelected = currentTab == AppTab.DOWNLOADS
                                    androidx.compose.foundation.layout.Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(60.dp)
                                            .clickable { currentTab = AppTab.DOWNLOADS },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_ziplane_logo),
                                            contentDescription = stringResource(R.string.nav_downloads),
                                            tint = if (downloadsSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stringResource(R.string.nav_downloads),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (downloadsSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (downloadsSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }

                                    androidx.compose.foundation.layout.Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(60.dp)
                                            .clickable {
                                                startActivity(Intent(this@MainActivity, BrowserActivity::class.java))
                                            },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_internet),
                                            contentDescription = stringResource(R.string.nav_browser),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stringResource(R.string.nav_browser),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    val settingsSelected = currentTab == AppTab.SETTINGS
                                    androidx.compose.foundation.layout.Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(60.dp)
                                            .clickable { currentTab = AppTab.SETTINGS },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_settings),
                                            contentDescription = stringResource(R.string.nav_settings),
                                            tint = if (settingsSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stringResource(R.string.nav_settings),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (settingsSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (settingsSelected) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInHorizontally(tween(180)) {
                                    if (targetState.ordinal >= initialState.ordinal) it / 10 else -it / 10
                                }).togetherWith(
                                    fadeOut(tween(140)) + slideOutHorizontally(tween(140)) {
                                        if (targetState.ordinal >= initialState.ordinal) -it / 10 else it / 10
                                    },
                                )
                            },
                            label = "tab_transition",
                        ) { tab ->
                        when (tab) {
                            AppTab.DOWNLOADS -> DownloadsScreen(
                                items = uiItems,
                                callbacks = callbacks,
                                errorMessage = errorMessage,
                                onOpenBrowser = {
                                    startActivity(Intent(this@MainActivity, BrowserActivity::class.java))
                                },
                                onAddDownload = { showManualAddDialog = true },
                                clearSelectionSignal = clearSelectionSignal,
                                onSelectionModeChanged = { isDownloadsSelectionMode = it },
                            )
                            AppTab.SETTINGS -> SettingsScreen(
                                settings = appSettings,
                                statusMessage = settingsStatusMessage,
                                onUpdateSettings = { updated ->
                                    scope.launch {
                                        settingsStore.update(updated)
                                        coordinator.updateSettings(updated.toQueueSettings())
                                        coordinator.setPreferredFolderUri(updated.downloadFolderUri)
                                        coordinator.setMaxAutoRetries(updated.maxAutoRetries)
                                    }
                                },
                                onPickFolder = { folderPickerLauncher.launch(downloadsInitialUri()) },
                                onClearBrowserData = {
                                    CookieManager.getInstance().removeAllCookies(null)
                                    CookieManager.getInstance().flush()
                                    WebStorage.getInstance().deleteAllData()
                                    settingsStatusMessage = getString(R.string.settings_browser_data_cleared)
                                },
                                onAddBrowserShortcut = { requestPinBrowserShortcut() },
                                onExportBackup = { exportBackupLauncher.launch("bdm_backup.txt") },
                                onImportBackup = { importBackupLauncher.launch(arrayOf("text/plain", "*/*")) },
                                onOpenBatterySettings = { openAppBatterySettings() },
                                onManageAdblockFilters = { showAdblockFilters = true },
                            )
                        }
                        }
                    }
                }
                }

                if (showManualAddDialog) {
                    var urlInput by remember { mutableStateOf("") }
                    AlertDialog(
                        onDismissRequest = { showManualAddDialog = false },
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        title = { Text(stringResource(R.string.manual_url_dialog_title)) },
                        text = {
                            OutlinedTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                label = { Text(stringResource(R.string.manual_url_dialog_label)) },
                                singleLine = false,
                                maxLines = 4,
                            )
                        },
                        confirmButton = {
                            TextButton(
                                enabled = urlInput.trim().startsWith("http://") ||
                                    urlInput.trim().startsWith("https://"),
                                onClick = {
                                    val cleanUrl = urlInput.trim()
                                    showManualAddDialog = false
                                    if (MediaPolicy.isYouTubeUrl(cleanUrl)) {
                                        errorMessage = getString(R.string.link_prompt_blocked_youtube)
                                    } else {
                                        val dir = defaultDownloadsDir()
                                        val guessed = FileNameSanitizer.sanitize(
                                            URLUtil.guessFileName(cleanUrl, null, null),
                                        )
                                        pendingDownload = PendingDownloadInfo(
                                            url = cleanUrl,
                                            suggestedFileName = guessed,
                                            savePathDisplay = FolderPathFormatter.toDisplayPath(
                                                appSettings.downloadFolderUri,
                                                dir.absolutePath,
                                            ),
                                            defaultConnections = appSettings.connectionsPerDownload,
                                            defaultWifiOnly = appSettings.wifiOnly,
                                        )
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.manual_url_dialog_next))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showManualAddDialog = false }) {
                                Text(stringResource(R.string.add_download_cancel))
                            }
                        },
                    )
                }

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
                            androidx.compose.foundation.layout.Column(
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
                                        onClick = {
                                            folderPickerLauncher.launch(downloadsInitialUri())
                                        },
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
                                    currentTab = AppTab.DOWNLOADS
                                }
                            },
                        )
                    }
                }

                pendingLinkPrompt?.let { prompt ->
                    AlertDialog(
                        onDismissRequest = { pendingLinkPrompt = null },
                        shape = RoundedCornerShape(10.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        title = {
                            Text(
                                stringResource(
                                    if (prompt.fromShare) R.string.link_prompt_title_shared
                                    else R.string.link_prompt_title_clipboard
                                )
                            )
                        },
                        text = { Text(prompt.url) },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    pendingLinkPrompt = null
                                    if (MediaPolicy.isYouTubeUrl(prompt.url)) {
                                        errorMessage = getString(R.string.link_prompt_blocked_youtube)
                                    } else {
                                        val dir = defaultDownloadsDir()
                                        val fileName = FileNameSanitizer.sanitize(
                                            prompt.url.toUri().lastPathSegment,
                                        )
                                        pendingDownload = PendingDownloadInfo(
                                            url = prompt.url,
                                            suggestedFileName = fileName,
                                            savePathDisplay = FolderPathFormatter.toDisplayPath(
                                                appSettings.downloadFolderUri,
                                                dir.absolutePath,
                                            ),
                                            defaultConnections = appSettings.connectionsPerDownload,
                                            defaultWifiOnly = appSettings.wifiOnly,
                                        )
                                    }
                                },
                            ) {
                                Text(stringResource(R.string.link_prompt_download))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { pendingLinkPrompt = null }) {
                                Text(stringResource(R.string.link_prompt_dismiss))
                            }
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getStringExtra(EXTRA_INITIAL_TAB) == TAB_SETTINGS) {
            showAdblockFilters = false
            requestedTab = AppTab.SETTINGS
        }
        handleIncomingShareIntent(intent)
    }

    override fun onResume() {
        super.onResume()
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val info = DownloadIntentParser.extract(
            context = this,
            intent = intent,
            settings = settingsStore.settings.value,
            defaultDir = defaultDownloadsDir(),
        ) ?: return

        if (MediaPolicy.isYouTubeUrl(info.url)) {
            pendingLinkPrompt = PendingLinkPrompt(url = info.url, fromShare = true)
            return
        }
        pendingDownload = info
    }

    private fun requestPinBrowserShortcut() {
        val shortcutManager = getSystemService(ShortcutManager::class.java)
        if (shortcutManager == null || !shortcutManager.isRequestPinShortcutSupported) {
            settingsStatusMessage = getString(R.string.settings_browser_shortcut_unsupported)
            return
        }
        val launchIntent = Intent(this, BrowserActivity::class.java).apply {
            action = Intent.ACTION_VIEW
        }
        val shortcut = ShortcutInfo.Builder(this, "bdm_browser_shortcut")
            .setShortLabel(getString(R.string.browser_app_name))
            .setLongLabel(getString(R.string.browser_app_name))
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(launchIntent)
            .build()
        shortcutManager.requestPinShortcut(shortcut, null)
        settingsStatusMessage = getString(R.string.settings_browser_shortcut_added)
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

    private fun openAppBatterySettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {}
    }

    private fun openDownloadedFile(path: String, fileName: String): Boolean {
        val file = File(path)
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, guessMimeType(fileName))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun shareDownloadedFile(path: String, fileName: String): Boolean {
        val file = File(path)
        if (!file.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = guessMimeType(fileName)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(
                Intent.createChooser(
                    intent,
                    getString(code.bot.bdm.feature.downloads.R.string.downloads_action_share),
                )
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    private fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val TAB_SETTINGS = "settings"
    }
}
