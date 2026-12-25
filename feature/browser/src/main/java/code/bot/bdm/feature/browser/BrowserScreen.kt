package code.bot.bdm.feature.browser

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    onDownloadIntercepted: (BrowserDownloadRequest) -> Unit,
    modifier: Modifier = Modifier,
    initialState: BrowserState = BrowserState(),
    adblockEnabled: Boolean = true,
    onAdblockEnabledChange: ((Boolean) -> Unit)? = null,
    onReturnToDownloads: (() -> Unit)? = null,
    onOpenSettings: (() -> Unit)? = null,
    onExitBrowser: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val sessionStore = remember(context) { BrowserSessionStore(context) }

    var state by remember { mutableStateOf(sessionStore.load()) }
    val activeTab = state.activeTab
    var isEditingAddress by remember { mutableStateOf(false) }
    var addressText by remember(activeTab.id, activeTab.url) { mutableStateOf(TextFieldValue(activeTab.url)) }
    var copiedClipboardUrl by remember { mutableStateOf<String?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSearchEngineMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showMediaSheet by remember { mutableStateOf(false) }

    var captureMediaEnabled by remember { mutableStateOf(true) }
    var blockPopupsEnabled by remember { mutableStateOf(true) }
    var siteAdblockAllowlist by remember { mutableStateOf(setOf<String>()) }
    var allowedPopupHosts by remember { mutableStateOf(setOf<String>()) }
    var pendingPopupUrl by remember { mutableStateOf<String?>(null) }
    var contextMenuTarget by remember { mutableStateOf<BrowserContextMenuTarget?>(null) }
    var detectedMedia by remember(activeTab.id) { mutableStateOf<List<DetectedMediaItem>>(emptyList()) }

    val webViews = remember { mutableStateMapOf<String, WebView>() }
    val favicons = remember { mutableStateMapOf<String, Bitmap>() }
    val faviconsByHost = remember { mutableStateMapOf<String, Bitmap>() }
    val addressFocusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state) {
        sessionStore.save(state)
    }

    DisposableEffect(Unit) {
        onDispose {
            webViews.values.forEach { webView ->
                webView.stopLoading()
                webView.destroy()
            }
            webViews.clear()
        }
    }

    val currentWebView = remember(activeTab.id, activeTab.isPrivate) {
        webViews.getOrPut(activeTab.id) {
            createConfiguredWebView(
                context = context,
                tab = activeTab,
                onPageStarted = { url ->
                    state = BrowserStateManager.updateTab(state, activeTab.id) {
                        it.copy(url = url, isLoading = true, progress = 10)
                    }
                },
                onPageFinished = { view, url, title ->
                    val current = state.tabs.firstOrNull { it.id == activeTab.id } ?: activeTab
                    state = BrowserStateManager.updateTab(state, activeTab.id) {
                        it.copy(
                            url = url,
                            title = title,
                            isLoading = false,
                            progress = 100,
                            canGoBack = view.canGoBack(),
                            canGoForward = view.canGoForward(),
                        )
                    }
                    state = BrowserStateManager.recordHistory(state, current, url, title)
                },
                onProgressChanged = { progress ->
                    state = BrowserStateManager.updateTab(state, activeTab.id) {
                        it.copy(progress = progress, isLoading = progress < 100)
                    }
                },
                onIconReceived = { icon ->
                    if (icon != null) {
                        favicons[activeTab.id] = icon
                        val host = try {
                            URI(state.tabs.firstOrNull { it.id == activeTab.id }?.url ?: activeTab.url).host?.lowercase()
                        } catch (_: Exception) {
                            null
                        }
                        if (!host.isNullOrBlank()) {
                            faviconsByHost[host] = icon
                        }
                    }
                },
                onSslErrorBlocked = {
                    bannerMessage = context.getString(R.string.browser_ssl_error_blocked)
                },
                onUnsafeSchemeBlocked = {
                    bannerMessage = context.getString(R.string.browser_unsafe_scheme_blocked)
                },
                onExternalAppRequested = { externalUrl ->
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = context.getString(R.string.browser_external_app_prompt),
                            actionLabel = context.getString(R.string.browser_external_app_open),
                            withDismissAction = true,
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            if (!launchExternalAppUrl(context, externalUrl)) {
                                bannerMessage = context.getString(R.string.browser_external_app_failed)
                            }
                        }
                    }
                },
                onDownload = { request ->
                    onDownloadIntercepted(request)
                },
                onMediaDetected = { item ->
                    if (captureMediaEnabled) {
                        detectedMedia = MediaDetector.addDetectedItem(detectedMedia, item)
                    }
                },
                onPopupRequested = { url, isUserGesture ->
                    if (!BrowserUrlUtils.isAllowedScheme(url)) {
                        if (isExternalAppScheme(url)) {
                            scope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    message = context.getString(R.string.browser_external_app_prompt),
                                    actionLabel = context.getString(R.string.browser_external_app_open),
                                    withDismissAction = true,
                                    duration = SnackbarDuration.Long,
                                )
                                if (result == SnackbarResult.ActionPerformed) {
                                    if (!launchExternalAppUrl(context, url)) {
                                        bannerMessage = context.getString(R.string.browser_external_app_failed)
                                    }
                                }
                            }
                        } else {
                            bannerMessage = context.getString(R.string.browser_unsafe_scheme_blocked)
                        }
                    } else if (blockPopupsEnabled && isSuspiciousAdPopupUrl(url)) {
                        return@createConfiguredWebView
                    } else {
                        val popupHost = try {
                            URI(url).host?.lowercase().orEmpty()
                        } catch (_: Exception) {
                            ""
                        }
                        val allowOpen = !blockPopupsEnabled ||
                            isUserGesture ||
                            (popupHost.isNotEmpty() && popupHost in allowedPopupHosts)
                        if (allowOpen) {
                            state = BrowserStateManager.openTab(
                                state = state,
                                url = url,
                                isPrivate = activeTab.isPrivate,
                                parentTabId = activeTab.id,
                            )
                        } else {
                            pendingPopupUrl = url
                        }
                    }
                },
                onContextMenu = { target ->
                    contextMenuTarget = target
                },
            )
        }
    }

    LaunchedEffect(activeTab.id, activeTab.isDesktopMode) {
        applyDesktopMode(currentWebView, activeTab.isDesktopMode)
    }

    LaunchedEffect(activeTab.id) {
        if (currentWebView.url.isNullOrBlank() && BrowserUrlUtils.isAllowedScheme(activeTab.url)) {
            currentWebView.loadUrl(activeTab.url)
        }
    }

    LaunchedEffect(isEditingAddress) {
        if (isEditingAddress) {
            copiedClipboardUrl = readClipboardHttpUrl(context)
            addressFocusRequester.requestFocus()
        } else {
            copiedClipboardUrl = null
        }
    }

    val isBookmarked = state.bookmarks.any { it.url == activeTab.url }
    val activeHost = remember(activeTab.url) {
        try {
            URI(activeTab.url).host?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }
    val isSiteAdblockDisabled = activeHost.isNotEmpty() && activeHost in siteAdblockAllowlist

    BackHandler(
        enabled = drawerState.isOpen ||
            isEditingAddress ||
            activeTab.canGoBack ||
            currentWebView.canGoBack() ||
            (activeTab.parentTabId != null && state.tabs.size > 1),
    ) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            isEditingAddress -> {
                addressText = TextFieldValue(activeTab.url)
                isEditingAddress = false
            }
            currentWebView.canGoBack() -> currentWebView.goBack()
            activeTab.parentTabId != null && state.tabs.size > 1 -> {
                val closingId = activeTab.id
                favicons.remove(closingId)
                val (updated, closedLastPrivate) = BrowserStateManager.closeTab(state, closingId)
                webViews.remove(closingId)?.let { view ->
                    view.stopLoading()
                    view.clearHistory()
                    view.destroy()
                }
                if (closedLastPrivate) {
                    clearSharedPrivateWebViewData()
                }
                state = updated
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerShape = RoundedCornerShape(0.dp),
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.width(300.dp),
            ) {
                TabsDrawerContent(
                    tabs = state.tabs,
                    activeIndex = state.activeTabIndex,
                    favicons = favicons,
                    canGoBack = activeTab.canGoBack,
                    canGoForward = activeTab.canGoForward,
                    onSelectTab = { index ->
                        state = BrowserStateManager.selectTab(state, index)
                        scope.launch { drawerState.close() }
                    },
                    onCloseTab = { tabId ->
                        favicons.remove(tabId)
                        val (updated, closedLastPrivate) = BrowserStateManager.closeTab(state, tabId)
                        webViews.remove(tabId)?.let { view ->
                            view.stopLoading()
                            view.clearHistory()
                            view.destroy()
                        }
                        if (closedLastPrivate) {
                            clearSharedPrivateWebViewData()
                        }
                        state = updated
                    },
                    onBack = {
                        if (currentWebView.canGoBack()) currentWebView.goBack()
                        scope.launch { drawerState.close() }
                    },
                    onHome = {
                        currentWebView.loadUrl(state.searchEngine.homeUrl)
                        scope.launch { drawerState.close() }
                    },
                    onForward = {
                        if (currentWebView.canGoForward()) currentWebView.goForward()
                        scope.launch { drawerState.close() }
                    },
                    onNewTab = {
                        state = BrowserStateManager.openTab(state, isPrivate = false)
                        scope.launch { drawerState.close() }
                    },
                    onExit = {
                        scope.launch { drawerState.close() }
                        onExitBrowser?.invoke() ?: onReturnToDownloads?.invoke()
                    },
                )
            }
        },
    ) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            floatingActionButton = {
                if (captureMediaEnabled && detectedMedia.isNotEmpty()) {
                    ExtendedFloatingActionButton(
                        onClick = { showMediaSheet = true },
                        icon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_audio_capture),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        text = { Text(stringResource(R.string.browser_media_fab_label, detectedMedia.size)) },
                    )
                }
            },
            topBar = {
                Column {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(modifier = Modifier.statusBarsPadding()) {
                        if (isEditingAddress) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (activeTab.url.startsWith("https://")) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_lock),
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Search,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                            if (addressText.text.isEmpty()) {
                                                Text(
                                                    text = stringResource(R.string.browser_address_hint),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                            BasicTextField(
                                                value = addressText,
                                                onValueChange = { addressText = it },
                                                singleLine = true,
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                ),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                                keyboardActions = KeyboardActions(
                                                    onGo = {
                                                        val resolved = BrowserUrlUtils.resolveInput(
                                                            addressText.text,
                                                            state.searchEngine,
                                                        )
                                                        addressText = TextFieldValue(resolved)
                                                        isEditingAddress = false
                                                        currentWebView.loadUrl(resolved)
                                                    },
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .focusRequester(addressFocusRequester),
                                            )
                                        }
                                        if (addressText.text.isNotEmpty()) {
                                            IconButton(
                                                onClick = { addressText = TextFieldValue("") },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Close,
                                                    contentDescription = stringResource(R.string.browser_clear_address),
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        addressText = TextFieldValue(activeTab.url)
                                        isEditingAddress = false
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.browser_back),
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface),
                                    color = if (activeTab.isPrivate) {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainer
                                    },
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clickable { scope.launch { drawerState.open() } },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = stringResource(R.string.browser_tab_count, state.tabs.size),
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clickable {
                                            val isHomePage = activeTab.url.isBlank() ||
                                                activeTab.url.trimEnd('/') == state.searchEngine.homeUrl.trimEnd('/')
                                            val initial = if (isHomePage) "" else activeTab.url
                                            addressText = TextFieldValue(
                                                text = initial,
                                                selection = TextRange(0, initial.length),
                                            )
                                            isEditingAddress = true
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(start = 10.dp, end = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_lock),
                                            contentDescription = null,
                                            tint = if (activeTab.url.startsWith("https://")) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = activeTab.url.ifBlank {
                                                stringResource(R.string.browser_address_hint)
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = { currentWebView.reload() },
                                            modifier = Modifier.size(34.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = stringResource(R.string.browser_reload),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        if (detectedMedia.isNotEmpty()) {
                                            showMediaSheet = true
                                        } else {
                                            onReturnToDownloads?.invoke()
                                        }
                                    },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ziplane_logo),
                                        contentDescription = stringResource(R.string.browser_downloads),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }

                                Box {
                                    IconButton(
                                        onClick = { showOverflowMenu = true },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.outline_more_vert_24),
                                            contentDescription = stringResource(R.string.browser_more_options),
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showOverflowMenu,
                                        onDismissRequest = { showOverflowMenu = false },
                                        shape = RoundedCornerShape(8.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        tonalElevation = 0.dp,
                                        modifier = Modifier.width(276.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                        ) {
                                            IconButton(
                                                onClick = {
                                                    showOverflowMenu = false
                                                    if (currentWebView.canGoBack()) currentWebView.goBack()
                                                },
                                                enabled = activeTab.canGoBack,
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowBack,
                                                    contentDescription = stringResource(R.string.browser_back),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    showOverflowMenu = false
                                                    if (currentWebView.canGoForward()) currentWebView.goForward()
                                                },
                                                enabled = activeTab.canGoForward,
                                            ) {
                                                Icon(
                                                    Icons.AutoMirrored.Filled.ArrowForward,
                                                    contentDescription = stringResource(R.string.browser_forward),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    showOverflowMenu = false
                                                    state = BrowserStateManager.toggleBookmark(
                                                        state,
                                                        activeTab.url,
                                                        activeTab.title,
                                                    )
                                                },
                                            ) {
                                                if (isBookmarked) {
                                                    Icon(
                                                        Icons.Default.Star,
                                                        contentDescription = stringResource(R.string.browser_remove_bookmark),
                                                        tint = MaterialTheme.colorScheme.primary,
                                                    )
                                                } else {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_star_outline),
                                                        contentDescription = stringResource(R.string.browser_bookmark_page),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    showOverflowMenu = false
                                                    currentWebView.reload()
                                                },
                                            ) {
                                                Icon(
                                                    Icons.Default.Refresh,
                                                    contentDescription = stringResource(R.string.browser_reload),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onOpenSettings?.invoke()
                                                },
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_settings),
                                                    contentDescription = stringResource(R.string.browser_settings),
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_new_tab)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                state = BrowserStateManager.openTab(state, isPrivate = false)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_switch_private)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_lock),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                state = BrowserStateManager.openTab(state, isPrivate = true)
                                            },
                                        )
                                        if (onReturnToDownloads != null) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.browser_return_to_app)) },
                                                leadingIcon = {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_ziplane_logo),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onReturnToDownloads()
                                                },
                                            )
                                        }
                                        if (onExitBrowser != null) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(R.string.browser_exit)) },
                                                leadingIcon = {
                                                    Icon(
                                                        painter = painterResource(R.drawable.ic_exit),
                                                        contentDescription = null,
                                                        modifier = Modifier.size(22.dp),
                                                    )
                                                },
                                                onClick = {
                                                    showOverflowMenu = false
                                                    onExitBrowser()
                                                },
                                            )
                                        }
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_block_ads)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_block_ads),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            trailingIcon = {
                                                Checkbox(checked = adblockEnabled, onCheckedChange = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                onAdblockEnabledChange?.invoke(!adblockEnabled)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_disable_adblock_site)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_disable_adblocker),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            trailingIcon = {
                                                Checkbox(checked = isSiteAdblockDisabled, onCheckedChange = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                if (activeHost.isNotEmpty()) {
                                                    siteAdblockAllowlist = if (isSiteAdblockDisabled) {
                                                        siteAdblockAllowlist - activeHost
                                                    } else {
                                                        siteAdblockAllowlist + activeHost
                                                    }
                                                }
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_block_popups)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_block_ads),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            trailingIcon = {
                                                Checkbox(checked = blockPopupsEnabled, onCheckedChange = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                blockPopupsEnabled = !blockPopupsEnabled
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_capture_media)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_audio_capture),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            trailingIcon = {
                                                Checkbox(checked = captureMediaEnabled, onCheckedChange = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                captureMediaEnabled = !captureMediaEnabled
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_desktop_mode)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_desktop),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            trailingIcon = {
                                                Checkbox(checked = activeTab.isDesktopMode, onCheckedChange = null)
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                val newDesktop = !activeTab.isDesktopMode
                                                state = BrowserStateManager.updateTab(state, activeTab.id) {
                                                    it.copy(isDesktopMode = newDesktop)
                                                }
                                                applyDesktopMode(currentWebView, newDesktop)
                                                currentWebView.reload()
                                            },
                                        )
                                        HorizontalDivider()
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_bookmarks)) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showBookmarksSheet = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_history)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_history),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showHistorySheet = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    "${stringResource(R.string.browser_search_engine)}: ${searchEngineLabel(state.searchEngine)}"
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Default.Search,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                showSearchEngineMenu = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.browser_clear_browsing_data)) },
                                            leadingIcon = {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_delete),
                                                    contentDescription = null,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                clearSharedPrivateWebViewData()
                                                state = BrowserStateManager.clearHistory(state)
                                                bannerMessage = context.getString(R.string.browser_data_cleared)
                                            },
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = showSearchEngineMenu,
                                        onDismissRequest = { showSearchEngineMenu = false },
                                        shape = RoundedCornerShape(8.dp),
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        tonalElevation = 0.dp,
                                    ) {
                                        SearchEngine.entries.forEach { engine ->
                                            DropdownMenuItem(
                                                text = { Text(searchEngineLabel(engine)) },
                                                onClick = {
                                                    showSearchEngineMenu = false
                                                    state = state.copy(searchEngine = engine)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        }
                    }

                    AnimatedVisibility(
                        visible = isEditingAddress && copiedClipboardUrl != null,
                        enter = fadeIn(tween(150)) + expandVertically(tween(150)),
                        exit = fadeOut(tween(120)) + shrinkVertically(tween(120)),
                    ) {
                        val copied = copiedClipboardUrl ?: return@AnimatedVisibility
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            tonalElevation = 3.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    isEditingAddress = false
                                    addressText = TextFieldValue(copied)
                                    currentWebView.loadUrl(copied)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.browser_link_you_copied),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = copied,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }

                    if (activeTab.isLoading && activeTab.progress in 1..99) {
                        ExpressiveWavyProgressBar(
                            progress = activeTab.progress / 100f,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (activeTab.isPrivate) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.browser_private_notice),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }

                    bannerMessage?.let { msg ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { bannerMessage = null }) {
                                    Text(stringResource(R.string.browser_dismiss))
                                }
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            var pullDistance by remember { mutableStateOf(0f) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .pointerInput(activeTab.id) {
                        awaitPointerEventScope {
                            var startY = 0f
                            var tracking = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull() ?: continue
                                if (change.pressed && !tracking && currentWebView.scrollY == 0) {
                                    startY = change.position.y
                                    tracking = true
                                } else if (change.pressed && tracking) {
                                    val dy = change.position.y - startY
                                    if (dy > 0f && currentWebView.scrollY == 0) {
                                        pullDistance = dy.coerceAtMost(220f)
                                    } else {
                                        pullDistance = 0f
                                    }
                                } else if (!change.pressed && tracking) {
                                    if (pullDistance >= 140f && currentWebView.scrollY == 0) {
                                        currentWebView.reload()
                                    }
                                    pullDistance = 0f
                                    tracking = false
                                }
                            }
                        }
                    },
            ) {
                key(activeTab.id) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { currentWebView },
                        update = { view ->
                            if (view.parent == null) {
                                (currentWebView.parent as? ViewGroup)?.removeView(currentWebView)
                            }
                        },
                    )
                }
                if (pullDistance > 20f) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = ((pullDistance / 3f).coerceAtMost(56f)).dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.browser_reload),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(8.dp)
                                .size(22.dp),
                        )
                    }
                }
            }
        }
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBookmarksSheet = false },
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
            BookmarksSheetContent(
                bookmarks = state.bookmarks,
                faviconsByHost = faviconsByHost,
                onOpen = { url ->
                    showBookmarksSheet = false
                    currentWebView.loadUrl(url)
                },
                onRemove = { url ->
                    state = BrowserStateManager.removeBookmark(state, url)
                },
            )
        }
    }

    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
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
            HistorySheetContent(
                entries = state.history,
                onOpen = { url ->
                    showHistorySheet = false
                    currentWebView.loadUrl(url)
                },
                onClear = {
                    state = BrowserStateManager.clearHistory(state)
                },
            )
        }
    }

    pendingPopupUrl?.let { popupUrl ->
        ModalBottomSheet(
            onDismissRequest = { pendingPopupUrl = null },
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
                    .padding(bottom = 28.dp),
            ) {
                Text(
                    text = stringResource(R.string.browser_popup_blocked_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.browser_popup_blocked_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = popupUrl,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { pendingPopupUrl = null },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.browser_popup_block))
                    }
                    Button(
                        onClick = {
                            val host = try {
                                URI(popupUrl).host?.lowercase().orEmpty()
                            } catch (_: Exception) {
                                ""
                            }
                            if (host.isNotEmpty()) {
                                allowedPopupHosts = allowedPopupHosts + host
                            }
                            pendingPopupUrl = null
                            state = BrowserStateManager.openTab(
                                state = state,
                                url = popupUrl,
                                isPrivate = activeTab.isPrivate,
                                parentTabId = activeTab.id,
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(R.string.browser_popup_allow_always), maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                TextButton(
                    onClick = {
                        pendingPopupUrl = null
                        state = BrowserStateManager.openTab(
                            state = state,
                            url = popupUrl,
                            isPrivate = activeTab.isPrivate,
                            parentTabId = activeTab.id,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.browser_popup_allow_once))
                }
            }
        }
    }

    contextMenuTarget?.let { target ->
        ModalBottomSheet(
            onDismissRequest = { contextMenuTarget = null },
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
            val headerUrl = target.linkUrl ?: target.imageUrl.orEmpty()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                if (headerUrl.isNotBlank()) {
                    Text(
                        text = headerUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                    HorizontalDivider()
                }
                target.linkUrl?.let { link ->
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_open_new_tab),
                        onClick = {
                            contextMenuTarget = null
                            state = BrowserStateManager.openTab(
                                state = state,
                                url = link,
                                isPrivate = activeTab.isPrivate,
                                parentTabId = activeTab.id,
                            )
                        },
                    )
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_open_private_tab),
                        onClick = {
                            contextMenuTarget = null
                            state = BrowserStateManager.openTab(
                                state = state,
                                url = link,
                                isPrivate = true,
                                parentTabId = activeTab.id,
                            )
                        },
                    )
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_copy_link),
                        onClick = {
                            contextMenuTarget = null
                            copyUrlToClipboard(context, link)
                            bannerMessage = context.getString(R.string.browser_ctx_link_copied)
                        },
                    )
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_download_link),
                        onClick = {
                            contextMenuTarget = null
                            triggerBrowserDownload(currentWebView, link, activeTab.isPrivate, onDownloadIntercepted)
                        },
                    )
                }
                target.imageUrl?.let { img ->
                    if (target.linkUrl != null) {
                        HorizontalDivider()
                    }
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_open_image),
                        onClick = {
                            contextMenuTarget = null
                            state = BrowserStateManager.openTab(
                                state = state,
                                url = img,
                                isPrivate = activeTab.isPrivate,
                                parentTabId = activeTab.id,
                            )
                        },
                    )
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_download_image),
                        onClick = {
                            contextMenuTarget = null
                            triggerBrowserDownload(currentWebView, img, activeTab.isPrivate, onDownloadIntercepted)
                        },
                    )
                    ContextMenuActionRow(
                        label = stringResource(R.string.browser_ctx_copy_image),
                        onClick = {
                            contextMenuTarget = null
                            copyUrlToClipboard(context, img)
                            bannerMessage = context.getString(R.string.browser_ctx_link_copied)
                        },
                    )
                }
            }
        }
    }

    if (showMediaSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMediaSheet = false },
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
            DetectedMediaSheetContent(
                items = detectedMedia,
                onDownload = { item ->
                    showMediaSheet = false
                    val cookies = CookieManager.getInstance().getCookie(item.url)
                    val userAgent = currentWebView.settings.userAgentString
                    onDownloadIntercepted(
                        BrowserDownloadRequest.create(
                            url = item.url,
                            suggestedFileName = item.fileName,
                            mimeType = item.mimeType,
                            contentLength = item.sizeBytes ?: -1L,
                            cookies = cookies,
                            userAgent = userAgent,
                            referer = activeTab.url,
                            isPrivateTab = activeTab.isPrivate,
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun TabsDrawerContent(
    tabs: List<BrowserTab>,
    activeIndex: Int,
    favicons: Map<String, Bitmap>,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onSelectTab: (Int) -> Unit,
    onCloseTab: (String) -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit,
    onForward: () -> Unit,
    onNewTab: () -> Unit,
    onExit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.AutoMirrored.Filled.List, contentDescription = null)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = stringResource(R.string.browser_tabs),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
        }
        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            itemsIndexed(tabs, key = { _, tab -> tab.id }) { index, tab ->
                val isSelected = index == activeIndex
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else androidx.compose.ui.graphics.Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTab(index) }
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.browser_tab_number, index + 1),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(26.dp),
                    )
                    val tabFavicon = favicons[tab.id]
                    if (tabFavicon != null) {
                        Image(
                            bitmap = tabFavicon.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_lock),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tab.title.ifBlank { stringResource(R.string.browser_untitled_tab) },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (tab.isPrivate) {
                            Text(
                                text = stringResource(R.string.browser_private_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    IconButton(onClick = { onCloseTab(tab.id) }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.browser_close_tab),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                }
            }
        }

        HorizontalDivider()

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onExit) {
                Icon(
                    painter = painterResource(R.drawable.ic_exit),
                    contentDescription = stringResource(R.string.browser_exit),
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(onClick = onBack, enabled = canGoBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.browser_back),
                )
            }
            IconButton(onClick = onHome) {
                Icon(
                    Icons.Default.Home,
                    contentDescription = stringResource(R.string.browser_home),
                )
            }
            IconButton(onClick = onForward, enabled = canGoForward) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = stringResource(R.string.browser_forward),
                )
            }
            IconButton(onClick = onNewTab) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = stringResource(R.string.browser_new_tab),
                )
            }
        }
    }
}

private data class BrowserContextMenuTarget(
    val linkUrl: String? = null,
    val imageUrl: String? = null,
)

@Composable
private fun ContextMenuActionRow(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun copyUrlToClipboard(context: Context, url: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText("URL", url))
}

private fun triggerBrowserDownload(
    webView: WebView,
    url: String,
    isPrivateTab: Boolean,
    onDownload: (BrowserDownloadRequest) -> Unit,
) {
    if (!BrowserUrlUtils.isAllowedScheme(url)) return
    val guessedName = code.bot.bdm.core.download.HttpFileInfoProber.extractFileNameFromUrl(url)
        ?: URLUtil.guessFileName(url, null, null)
    val cookies = CookieManager.getInstance().getCookie(url)
    val userAgent = webView.settings.userAgentString
    val referer = webView.url
    onDownload(
        BrowserDownloadRequest.create(
            url = url,
            suggestedFileName = guessedName,
            mimeType = null,
            contentLength = -1L,
            cookies = cookies,
            userAgent = userAgent,
            referer = referer,
            isPrivateTab = isPrivateTab,
        ),
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: android.content.Context,
    tab: BrowserTab,
    onPageStarted: (String) -> Unit,
    onPageFinished: (WebView, String, String) -> Unit,
    onProgressChanged: (Int) -> Unit,
    onIconReceived: (Bitmap?) -> Unit,
    onSslErrorBlocked: () -> Unit,
    onUnsafeSchemeBlocked: () -> Unit,
    onExternalAppRequested: (String) -> Unit,
    onDownload: (BrowserDownloadRequest) -> Unit,
    onMediaDetected: (DetectedMediaItem) -> Unit,
    onPopupRequested: (String, Boolean) -> Unit,
    onContextMenu: (BrowserContextMenuTarget) -> Unit,
): WebView {
    return WebView(context).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )

        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = !tab.isPrivate
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            cacheMode = if (tab.isPrivate) WebSettings.LOAD_NO_CACHE else WebSettings.LOAD_DEFAULT
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            useWideViewPort = tab.isDesktopMode
            loadWithOverviewMode = tab.isDesktopMode
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(this, !tab.isPrivate)

        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView,
                request: WebResourceRequest,
            ): WebResourceResponse? {
                val url = request.url.toString()
                val acceptHeader = request.requestHeaders["Accept"]
                val detected = MediaDetector.detect(url = url, mimeType = acceptHeader)
                if (detected != null) {
                    view.post { onMediaDetected(detected) }
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                return when {
                    BrowserUrlUtils.isAllowedScheme(url) -> false
                    isExternalAppScheme(url) -> {
                        onExternalAppRequested(url)
                        true
                    }
                    else -> {
                        onUnsafeSchemeBlocked()
                        true
                    }
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (url != null) onPageStarted(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (url != null) onPageFinished(view, url, view.title.orEmpty())
            }

            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler?,
                error: SslError?,
            ) {
                handler?.cancel()
                onSslErrorBlocked()
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgressChanged(newProgress)
            }

            override fun onReceivedIcon(view: WebView?, icon: Bitmap?) {
                onIconReceived(icon)
            }

            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?,
            ): Boolean {
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                var handled = false
                val tempWebView = WebView(context)
                tempWebView.webViewClient = object : WebViewClient() {
                    private fun dispatchPopup(url: String?, popupView: WebView) {
                        if (handled) return
                        handled = true
                        if (!url.isNullOrBlank()) {
                            onPopupRequested(url, isUserGesture)
                        }
                        popupView.stopLoading()
                        popupView.destroy()
                    }

                    override fun shouldOverrideUrlLoading(
                        popupView: WebView,
                        request: WebResourceRequest,
                    ): Boolean {
                        dispatchPopup(request.url.toString(), popupView)
                        return true
                    }

                    override fun onPageStarted(
                        popupView: WebView,
                        url: String?,
                        favicon: Bitmap?,
                    ) {
                        dispatchPopup(url, popupView)
                    }
                }
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }
        }

        setOnLongClickListener { view ->
            val webView = view as? WebView ?: return@setOnLongClickListener false
            val result = webView.hitTestResult
            when (result.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                    val link = result.extra?.takeIf { BrowserUrlUtils.isAllowedScheme(it) }
                        ?: return@setOnLongClickListener false
                    onContextMenu(BrowserContextMenuTarget(linkUrl = link))
                    true
                }
                WebView.HitTestResult.IMAGE_TYPE -> {
                    val img = result.extra?.takeIf { BrowserUrlUtils.isAllowedScheme(it) }
                        ?: return@setOnLongClickListener false
                    onContextMenu(BrowserContextMenuTarget(imageUrl = img))
                    true
                }
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                    val fallbackImg = result.extra?.takeIf { BrowserUrlUtils.isAllowedScheme(it) }
                    val handler = Handler(Looper.getMainLooper()) { msg ->
                        val link = msg.data?.getString("url")?.takeIf { BrowserUrlUtils.isAllowedScheme(it) }
                        val img = msg.data?.getString("src")?.takeIf { BrowserUrlUtils.isAllowedScheme(it) }
                            ?: fallbackImg
                        if (link != null || img != null) {
                            onContextMenu(BrowserContextMenuTarget(linkUrl = link, imageUrl = img))
                        }
                        true
                    }
                    webView.requestFocusNodeHref(Message.obtain(handler))
                    true
                }
                else -> false
            }
        }

        setDownloadListener { url, userAgent, contentDisposition, mimeType, contentLength ->
            if (!BrowserUrlUtils.isAllowedScheme(url)) {
                onUnsafeSchemeBlocked()
                return@setDownloadListener
            }
            val guessedName = code.bot.bdm.core.download.HttpFileInfoProber
                .parseContentDispositionFileName(contentDisposition)
                ?: code.bot.bdm.core.download.HttpFileInfoProber.extractFileNameFromUrl(url)
                ?: URLUtil.guessFileName(url, contentDisposition, mimeType)
            val cookies = CookieManager.getInstance().getCookie(url)
            val referer = this.url
            onDownload(
                BrowserDownloadRequest.create(
                    url = url,
                    suggestedFileName = guessedName,
                    mimeType = mimeType,
                    contentLength = contentLength,
                    cookies = cookies,
                    userAgent = userAgent,
                    referer = referer,
                    isPrivateTab = tab.isPrivate,
                ),
            )
        }

        if (BrowserUrlUtils.isAllowedScheme(tab.url)) {
            loadUrl(tab.url)
        }
    }
}

private fun applyDesktopMode(webView: WebView, enabled: Boolean) {
    webView.settings.apply {
        userAgentString = if (enabled) BrowserUrlUtils.DESKTOP_USER_AGENT else null
        useWideViewPort = enabled
        loadWithOverviewMode = enabled
    }
}

private fun clearSharedPrivateWebViewData() {
    CookieManager.getInstance().removeSessionCookies(null)
    CookieManager.getInstance().flush()
    WebStorage.getInstance().deleteAllData()
}

@Composable
private fun BookmarksSheetContent(
    bookmarks: List<Bookmark>,
    faviconsByHost: Map<String, Bitmap>,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.browser_bookmarks),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (bookmarks.isEmpty()) {
            Text(
                text = stringResource(R.string.browser_empty_bookmarks),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn {
                items(bookmarks, key = { it.url }) { bookmark ->
                    val host = remember(bookmark.url) {
                        try {
                            URI(bookmark.url).host?.lowercase().orEmpty()
                        } catch (_: Exception) {
                            ""
                        }
                    }
                    val iconBitmap = faviconsByHost[host]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(bookmark.url) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (iconBitmap != null) {
                                    Image(
                                        bitmap = iconBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_internet),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bookmark.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                bookmark.url,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { onRemove(bookmark.url) }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_delete),
                                contentDescription = stringResource(R.string.browser_delete),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun HistorySheetContent(
    entries: List<HistoryEntry>,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.browser_history),
                style = MaterialTheme.typography.titleLarge,
            )
            if (entries.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text(stringResource(R.string.browser_clear_history))
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        if (entries.isEmpty()) {
            Text(
                text = stringResource(R.string.browser_empty_history),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn {
                items(entries, key = { it.id }) { entry ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(entry.url) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            entry.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun DetectedMediaSheetContent(
    items: List<DetectedMediaItem>,
    onDownload: (DetectedMediaItem) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            text = stringResource(R.string.browser_media_sheet_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(12.dp))
        LazyColumn {
            items(items, key = { it.url }) { item ->
                val typeLabel = stringResource(
                    when (item.type) {
                        MediaType.VIDEO -> R.string.browser_media_type_video
                        MediaType.AUDIO -> R.string.browser_media_type_audio
                        MediaType.HLS_STREAM -> R.string.browser_media_type_hls
                    }
                )
                val sizeLabel = MediaDetector.formatSize(item.sizeBytes)
                    ?: stringResource(R.string.browser_media_size_unknown)
                val meta = buildList {
                    add(typeLabel)
                    item.qualityLabel?.let { add(it) }
                    add(sizeLabel)
                }.joinToString(" · ")

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.fileName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        when (item.supportStatus) {
                            MediaSupportStatus.UNSUPPORTED_YOUTUBE -> {
                                Text(
                                    text = stringResource(R.string.browser_media_unsupported_youtube),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            MediaSupportStatus.UNSUPPORTED_ENCRYPTED -> {
                                Text(
                                    text = stringResource(R.string.browser_media_unsupported_encrypted),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            MediaSupportStatus.SUPPORTED -> Unit
                        }
                    }
                    if (item.isSupported) {
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(onClick = { onDownload(item) }) {
                            Text(stringResource(R.string.browser_media_download))
                        }
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun ExpressiveWavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "wavy_progress")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave_phase",
    )
    val activeColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Canvas(modifier = modifier.height(5.dp)) {
        val midY = size.height / 2f
        val endX = (progress.coerceIn(0f, 1f)) * size.width
        drawLine(
            color = trackColor,
            start = androidx.compose.ui.geometry.Offset(endX, midY),
            end = androidx.compose.ui.geometry.Offset(size.width, midY),
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round,
        )
        if (endX > 0f) {
            val path = Path()
            val amp = 1.6.dp.toPx()
            val freq = 0.08f
            var x = 0f
            path.moveTo(0f, midY + kotlin.math.sin(phase) * amp)
            while (x <= endX) {
                path.lineTo(x, midY + kotlin.math.sin(x * freq + phase) * amp)
                x += 4f
            }
            drawPath(
                path = path,
                color = activeColor,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
            )
        }
    }
}

private val DANGEROUS_SCHEMES = setOf("javascript", "file", "content", "data", "blob", "about")
private val SUSPICIOUS_AD_TLDS = setOf(
    "cfd", "sbs", "cyou", "buzz", "click", "icu", "rest", "quest", "bond",
    "gq", "ml", "cf", "tk", "ga",
)
private val SUSPICIOUS_REDIRECT_PREFIXES = listOf("/cx/", "/afu.php", "/pop/", "/clk/", "/redirect/")

private fun isSuspiciousAdPopupUrl(url: String): Boolean {
    val uri = try {
        URI(url.trim())
    } catch (_: Exception) {
        return false
    }
    val host = uri.host?.lowercase() ?: return false
    val tld = host.substringAfterLast('.', missingDelimiterValue = "")
    val path = uri.rawPath.orEmpty()
    val lowerPath = path.lowercase()
    if (tld in SUSPICIOUS_AD_TLDS) {
        if (SUSPICIOUS_REDIRECT_PREFIXES.any { lowerPath.startsWith(it) || lowerPath.contains(it) }) {
            return true
        }
        if (hasHighEntropyPathSegment(path, minLength = 28)) return true
    }
    return hasHighEntropyPathSegment(path, minLength = 56)
}

private fun hasHighEntropyPathSegment(path: String, minLength: Int): Boolean {
    for (segment in path.split('/')) {
        if (segment.length < minLength) continue
        val hasUpper = segment.any { it.isUpperCase() }
        val hasLower = segment.any { it.isLowerCase() }
        val hasDigit = segment.any { it.isDigit() }
        val hasJunk = segment.any { it == '*' || it == '_' }
        if (listOf(hasUpper, hasLower, hasDigit, hasJunk).count { it } >= 3) return true
    }
    return false
}

private fun isExternalAppScheme(url: String): Boolean {
    val scheme = try {
        URI(url.trim()).scheme?.lowercase() ?: return false
    } catch (_: Exception) {
        return false
    }
    return scheme != "http" && scheme != "https" && scheme !in DANGEROUS_SCHEMES
}

private fun launchExternalAppUrl(context: Context, url: String): Boolean {
    return try {
        val intent = if (url.startsWith("intent:", ignoreCase = true)) {
            Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                component = null
                selector = null
            }
        } else {
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}

private fun readClipboardHttpUrl(context: Context): String? {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    val clip = cb.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val text = clip.getItemAt(0).coerceToText(context)?.toString() ?: return null
    val match = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(text) ?: return null
    return match.value.trimEnd('.', ',', ';', ')', ']')
}

@Composable
private fun searchEngineLabel(engine: SearchEngine): String = stringResource(
    when (engine) {
        SearchEngine.DUCKDUCKGO -> R.string.browser_search_engine_ddg
        SearchEngine.STARTPAGE -> R.string.browser_search_engine_startpage
        SearchEngine.BRAVE -> R.string.browser_search_engine_brave
        SearchEngine.MOJEEK -> R.string.browser_search_engine_mojeek
    }
)

@Preview(showBackground = true)
@Composable
private fun TabsDrawerPreview() {
    val tabs = listOf(
        BrowserTab(url = "https://duckduckgo.com/", title = "DuckDuckGo"),
        BrowserTab(url = "https://github.com/Binondi/Ziplane", title = "Ziplane Repository"),
    )
    MaterialTheme {
        TabsDrawerContent(
            tabs = tabs,
            activeIndex = 1,
            favicons = emptyMap(),
            canGoBack = true,
            canGoForward = false,
            onSelectTab = {},
            onCloseTab = {},
            onBack = {},
            onHome = {},
            onForward = {},
            onNewTab = {},
            onExit = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BookmarksSheetPreview() {
    val bookmarks = listOf(
        Bookmark(url = "https://github.com/Binondi/Ziplane", title = "Ziplane"),
        Bookmark(url = "https://duckduckgo.com/", title = "DuckDuckGo"),
    )
    MaterialTheme {
        BookmarksSheetContent(
            bookmarks = bookmarks,
            faviconsByHost = emptyMap(),
            onOpen = {},
            onRemove = {},
        )
    }
}
