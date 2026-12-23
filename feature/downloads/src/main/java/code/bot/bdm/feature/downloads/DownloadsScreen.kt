package code.bot.bdm.feature.downloads

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import code.bot.bdm.core.download.DownloadStatus
import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.SegmentState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    items: List<DownloadItemUi>,
    callbacks: DownloadsCallbacks,
    modifier: Modifier = Modifier,
    errorMessage: String? = null,
    onOpenBrowser: (() -> Unit)? = null,
    onAddDownload: (() -> Unit)? = null,
    clearSelectionSignal: Int = 0,
    onSelectionModeChanged: (Boolean) -> Unit = {},
) {
    var selectedTab by rememberSaveable { mutableStateOf(DownloadTab.ALL) }
    var selectedCategory by rememberSaveable { mutableStateOf(DownloadCategory.ALL) }
    var sortOrder by rememberSaveable { mutableStateOf(DownloadSortOrder.NEWEST) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<String>()) }
    var detailsItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<DownloadItemUi?>(null) }
    var refreshLinkTarget by remember { mutableStateOf<DownloadItemUi?>(null) }
    var deleteTargets by remember { mutableStateOf<Set<String>?>(null) }
    var isRefreshing by remember { mutableStateOf(false) }
    val refreshScope = rememberCoroutineScope()

    val isSelectionMode = selectedIds.isNotEmpty()
    val listState = rememberLazyListState()

    LaunchedEffect(isSelectionMode) {
        onSelectionModeChanged(isSelectionMode)
    }
    LaunchedEffect(clearSelectionSignal) {
        if (clearSelectionSignal > 0 && selectedIds.isNotEmpty()) {
            selectedIds = emptySet()
        }
    }

    val counts by produceState(initialValue = Triple(0, 0, 0), items) {
        value = withContext(Dispatchers.Default) {
            var active = 0
            var done = 0
            for (item in items) {
                if (item.isActiveTabItem) active++
                else if (item.isDoneTabItem) done++
            }
            Triple(items.size, active, done)
        }
    }

    val visibleItems by produceState(
        initialValue = emptyList(),
        items,
        selectedTab,
        selectedCategory,
        searchQuery,
        sortOrder,
    ) {
        value = withContext(Dispatchers.Default) {
            DownloadsFilterEngine.filterAndSort(
                items = items,
                tab = selectedTab,
                category = selectedCategory,
                query = searchQuery,
                sortOrder = sortOrder,
            )
        }
    }

    val detailsItem = remember(detailsItemId, items) {
        detailsItemId?.let { id -> items.firstOrNull { it.id == id } }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (!isSelectionMode && onAddDownload != null) {
                FloatingActionButton(
                    onClick = onAddDownload,
                    shape = RoundedCornerShape(10.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.downloads_add_download),
                    )
                }
            }
        },
        topBar = {
            if (isSelectionMode) {
                SelectionTopBar(
                    selectedCount = selectedIds.size,
                    onClearSelection = { selectedIds = emptySet() },
                    onSelectAll = { selectedIds = visibleItems.map { it.id }.toSet() },
                    onPauseSelected = {
                        callbacks.onPauseSelected(selectedIds)
                        selectedIds = emptySet()
                    },
                    onResumeSelected = {
                        callbacks.onResumeSelected(selectedIds)
                        selectedIds = emptySet()
                    },
                    onDeleteSelected = { deleteTargets = selectedIds },
                )
            } else {
                DownloadsTopBar(
                    totalCount = counts.first,
                    searchExpanded = searchExpanded,
                    searchQuery = searchQuery,
                    onOpenSearch = { searchExpanded = true },
                    onCloseSearch = {
                        searchExpanded = false
                        searchQuery = ""
                    },
                    onQueryChange = { searchQuery = it },
                    onOpenBrowser = onOpenBrowser,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!errorMessage.isNullOrBlank()) {
                ErrorBanner(
                    message = errorMessage,
                    onDismiss = callbacks.onDismissError,
                )
            }

            if (!isSelectionMode) {
                SegmentedTabBar(
                    selectedTab = selectedTab,
                    totalCount = counts.first,
                    activeCount = counts.second,
                    doneCount = counts.third,
                    onSelectTab = { tab ->
                        selectedTab = tab
                        selectedIds = emptySet()
                    },
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            FilterAndSortRow(
                selectedCategory = selectedCategory,
                sortOrder = sortOrder,
                onSelectCategory = { selectedCategory = it },
                onSelectSort = { sortOrder = it },
            )

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        isRefreshing = true
                        refreshScope.launch {
                            delay(650L)
                            isRefreshing = false
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (visibleItems.isEmpty()) {
                        val hasActiveFilters = searchQuery.isNotBlank() || selectedCategory != DownloadCategory.ALL
                        EmptyDownloadsState(
                            tab = selectedTab,
                            hasFilters = hasActiveFilters,
                            onClearFilters = {
                                searchQuery = ""
                                searchExpanded = false
                                selectedCategory = DownloadCategory.ALL
                            },
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 12.dp,
                                end = 12.dp,
                                top = 6.dp,
                                bottom = 84.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(
                                items = visibleItems,
                                key = { it.id },
                                contentType = { it.status },
                            ) { item ->
                                val isSelected = item.id in selectedIds
                                DownloadRow(
                                    item = item,
                                    isSelected = isSelected,
                                    isSelectionMode = isSelectionMode,
                                    onClick = {
                                        if (isSelectionMode) {
                                            selectedIds = toggleSelection(selectedIds, item.id)
                                        } else {
                                            detailsItemId = item.id
                                        }
                                    },
                                    onLongClick = {
                                        selectedIds = toggleSelection(selectedIds, item.id)
                                    },
                                    onOpen = { callbacks.onOpen(item) },
                                    onShare = { callbacks.onShare(item) },
                                    onRename = { renameTarget = item },
                                    onDelete = { deleteTargets = setOf(item.id) },
                                    onPause = { callbacks.onPause(item) },
                                    onResume = { callbacks.onResume(item) },
                                    onRedownload = { callbacks.onRedownload(item) },
                                    onRefreshLink = { refreshLinkTarget = item },
                                    onRefreshLinkInBrowser = { callbacks.onRefreshLinkInBrowser(item) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (detailsItem != null) {
        DownloadPropertiesDialog(
            item = detailsItem,
            onDismiss = { detailsItemId = null },
            onOpen = {
                detailsItemId = null
                callbacks.onOpen(detailsItem)
            },
            onShare = {
                detailsItemId = null
                callbacks.onShare(detailsItem)
            },
            onPause = { callbacks.onPause(detailsItem) },
            onResume = { callbacks.onResume(detailsItem) },
        )
    }

    renameTarget?.let { target ->
        RenameDownloadDialog(
            initialName = target.fileName,
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                callbacks.onRename(target, FileNameSanitizer.sanitize(newName))
            },
        )
    }

    refreshLinkTarget?.let { target ->
        RefreshLinkDialog(
            initialUrl = target.sourceUrl,
            onDismiss = { refreshLinkTarget = null },
            onConfirm = { newUrl ->
                refreshLinkTarget = null
                callbacks.onRefreshLink(target, newUrl.trim())
            },
        )
    }

    deleteTargets?.let { ids ->
        DeleteDownloadsDialog(
            count = ids.size,
            onDismiss = { deleteTargets = null },
            onConfirm = { deleteFile ->
                deleteTargets = null
                selectedIds = selectedIds - ids
                callbacks.onDelete(ids, deleteFile)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadsTopBar(
    totalCount: Int,
    searchExpanded: Boolean,
    searchQuery: String,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenBrowser: (() -> Unit)?,
) {
    AnimatedContent(
        targetState = searchExpanded,
        transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(120))) },
        label = "downloads_topbar_search",
    ) { isSearching ->
    if (isSearching) {
        TopAppBar(
            title = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.downloads_search_hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            actions = {
                IconButton(onClick = onCloseSearch) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.downloads_search_close),
                    )
                }
            },
        )
    } else {
        TopAppBar(
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ziplane_logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = stringResource(R.string.downloads_title),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            actions = {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(36.dp),
                ) {
                    IconButton(onClick = onOpenSearch) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = stringResource(R.string.downloads_search_open),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (onOpenBrowser != null) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(36.dp),
                    ) {
                        IconButton(onClick = onOpenBrowser) {
                            Icon(
                                painter = painterResource(R.drawable.ic_internet),
                                contentDescription = stringResource(R.string.downloads_open_browser),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
            },
        )
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onPauseSelected: () -> Unit,
    onResumeSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onClearSelection) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.downloads_clear_selection),
                )
            }
        },
        title = { Text(stringResource(R.string.downloads_selected_count, selectedCount)) },
        actions = {
            IconButton(onClick = onResumeSelected) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = stringResource(R.string.downloads_action_resume),
                )
            }
            IconButton(onClick = onDeleteSelected) {
                Icon(
                    painter = painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.downloads_action_delete),
                    modifier = Modifier.size(22.dp),
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.outline_more_vert_24),
                        contentDescription = stringResource(R.string.downloads_more_options),
                        modifier = Modifier.size(22.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    shape = RoundedCornerShape(8.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 0.dp,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.downloads_select_all)) },
                        onClick = {
                            menuExpanded = false
                            onSelectAll()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.downloads_action_pause)) },
                        onClick = {
                            menuExpanded = false
                            onPauseSelected()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun SegmentedTabBar(
    selectedTab: DownloadTab,
    totalCount: Int,
    activeCount: Int,
    doneCount: Int,
    onSelectTab: (DownloadTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val entries = listOf(
                Triple(DownloadTab.ALL, stringResource(R.string.downloads_tab_all), totalCount),
                Triple(DownloadTab.ACTIVE, stringResource(R.string.downloads_tab_active), activeCount),
                Triple(DownloadTab.DONE, stringResource(R.string.downloads_tab_done), doneCount),
            )
            entries.forEach { (tab, label, count) ->
                val isSelected = tab == selectedTab
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isSelected) MaterialTheme.colorScheme.surfaceContainerLowest
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                        )
                        .clickable { onSelectTab(tab) },
                ) {
                    Text(
                        text = "$label $count",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterAndSortRow(
    selectedCategory: DownloadCategory,
    sortOrder: DownloadSortOrder,
    onSelectCategory: (DownloadCategory) -> Unit,
    onSelectSort: (DownloadSortOrder) -> Unit,
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            FilterChip(
                selected = false,
                onClick = { sortMenuExpanded = true },
                label = {
                    Text(stringResource(R.string.downloads_sort_label, sortOrderLabel(sortOrder)))
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
            DropdownMenu(
                expanded = sortMenuExpanded,
                onDismissRequest = { sortMenuExpanded = false },
                shape = RoundedCornerShape(20.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 4.dp,
            ) {
                DownloadSortOrder.entries.forEach { order ->
                    DropdownMenuItem(
                        text = { Text(sortOrderLabel(order)) },
                        onClick = {
                            sortMenuExpanded = false
                            onSelectSort(order)
                        },
                    )
                }
            }
        }

        DownloadCategory.entries.forEach { category ->
            FilterChip(
                selected = selectedCategory == category,
                onClick = { onSelectCategory(category) },
                label = { Text(categoryLabel(category)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(
    item: DownloadItemUi,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onRedownload: () -> Unit,
    onRefreshLink: () -> Unit,
    onRefreshLinkInBrowser: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sep = stringResource(R.string.downloads_meta_separator)

    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(4.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        val progressFillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

        Box(modifier = Modifier.fillMaxWidth()) {
            if (item.status == DownloadStatus.COMPLETED) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRect(
                        color = progressFillColor,
                        topLeft = Offset.Zero,
                        size = size,
                    )
                }
            } else if (item.totalBytes > 0L && (item.segments.isNotEmpty() || item.downloadedBytes > 0L)) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val widthPx = size.width
                    val heightPx = size.height
                    if (item.segments.isNotEmpty()) {
                        for (seg in item.segments) {
                            val startFrac = (seg.start.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                            val endFrac = ((seg.start + seg.downloaded).toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                            val leftX = startFrac * widthPx
                            val fillW = ((endFrac - startFrac) * widthPx).coerceAtLeast(0f)
                            if (fillW > 0f) {
                                drawRect(
                                    color = progressFillColor,
                                    topLeft = Offset(leftX, 0f),
                                    size = Size(fillW, heightPx),
                                )
                            }
                            if (seg.start > 0L) {
                                drawLine(
                                    color = dividerColor,
                                    start = Offset(leftX, 0f),
                                    end = Offset(leftX, heightPx),
                                    strokeWidth = 1f,
                                )
                            }
                        }
                    } else {
                        val fillW = item.progressFraction * widthPx
                        if (fillW > 0f) {
                            drawRect(
                                color = progressFillColor,
                                topLeft = Offset.Zero,
                                size = Size(fillW, heightPx),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(fileTypeIconRes(item.category)),
                            contentDescription = categoryLabel(item.category),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.fileName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val supportsResume = item.segments.size > 1 || item.totalBytes > 0L
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (supportsResume) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                    ) {
                        Text(
                            text = stringResource(
                                R.string.downloads_resume_tag,
                                stringResource(
                                    if (supportsResume) R.string.downloads_prop_resume_yes
                                    else R.string.downloads_prop_resume_no
                                ),
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (supportsResume) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                val sizeText = if (item.totalBytes > 0L) {
                    "${DownloadsFilterEngine.formatBytes(item.downloadedBytes)} / ${DownloadsFilterEngine.formatBytes(item.totalBytes)}"
                } else {
                    stringResource(R.string.downloads_size_unknown)
                }

                val metaParts = buildList {
                    add(statusLabel(item.status))
                    add(sizeText)
                    if (item.status == DownloadStatus.RUNNING && (item.speedBytesPerSec > 0L || item.avgSpeedBytesPerSec > 0L)) {
                        add(
                            stringResource(
                                R.string.downloads_speed_avg_total,
                                DownloadsFilterEngine.formatSpeed(item.avgSpeedBytesPerSec),
                                DownloadsFilterEngine.formatSpeed(item.speedBytesPerSec),
                            )
                        )
                        item.etaSeconds?.let { eta ->
                            add(stringResource(R.string.downloads_eta_left, DownloadsFilterEngine.formatEta(eta)))
                        }
                    }
                }

                Text(
                    text = metaParts.joinToString(sep),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (item.status == DownloadStatus.RUNNING ||
                    item.status == DownloadStatus.PAUSED ||
                    item.status == DownloadStatus.WAITING_NETWORK ||
                    item.status == DownloadStatus.QUEUED
                ) {
                    Spacer(modifier = Modifier.height(6.dp))
                    if (item.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { item.progressFraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else if (item.status == DownloadStatus.RUNNING) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }

                if (item.status == DownloadStatus.FAILED && !item.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (!isSelectionMode) {
                if (item.status != DownloadStatus.COMPLETED) {
                    IconButton(
                        onClick = {
                            if (item.status == DownloadStatus.RUNNING) onPause() else onResume()
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        if (item.status == DownloadStatus.RUNNING) {
                            PauseBarsIcon()
                        } else {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.downloads_action_resume),
                            )
                        }
                    }
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            painter = painterResource(R.drawable.outline_more_vert_24),
                            contentDescription = stringResource(R.string.downloads_more_options),
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 4.dp,
                    ) {
                        if (item.status == DownloadStatus.RUNNING) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_action_pause)) },
                                onClick = {
                                    menuExpanded = false
                                    onPause()
                                },
                            )
                        } else if (item.status == DownloadStatus.PAUSED ||
                            item.status == DownloadStatus.FAILED ||
                            item.status == DownloadStatus.WAITING_NETWORK ||
                            item.status == DownloadStatus.CANCELLED
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_action_resume)) },
                                onClick = {
                                    menuExpanded = false
                                    onResume()
                                },
                            )
                            if (item.status == DownloadStatus.FAILED || item.status == DownloadStatus.CANCELLED) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_action_redownload)) },
                                    leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRedownload()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_action_refresh_link)) },
                                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onRefreshLink()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.downloads_action_refresh_in_browser)) },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_internet),
                                            contentDescription = null,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onRefreshLinkInBrowser()
                                    },
                                )
                            }
                        }
                        if (item.status == DownloadStatus.COMPLETED) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_action_open)) },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpen()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.downloads_action_share)) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onShare()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.downloads_action_rename)) },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.downloads_action_delete)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_delete),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadPropertiesDialog(
    item: DownloadItemUi,
    onDismiss: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var md5Result by remember(item.id) { mutableStateOf<String?>(null) }
    var sha256Result by remember(item.id) { mutableStateOf<String?>(null) }
    var computingMd5 by remember(item.id) { mutableStateOf(false) }
    var computingSha by remember(item.id) { mutableStateOf(false) }

    val calculatingText = stringResource(R.string.downloads_prop_calculating)
    val missingText = stringResource(R.string.downloads_prop_file_missing)
    val dateText = remember(item.createdAtEpochMs) {
        if (item.createdAtEpochMs > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(item.createdAtEpochMs))
        } else {
            "—"
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
        SelectionContainer {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.downloads_properties_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(modifier = Modifier.height(4.dp))

                PropertyRow(stringResource(R.string.downloads_prop_name), item.fileName, context)
                if (item.sourceUrl.isNotBlank()) {
                    PropertyRow(stringResource(R.string.downloads_prop_link), item.sourceUrl, context)
                } else if (item.sourceHost.isNotBlank()) {
                    PropertyRow(stringResource(R.string.downloads_details_host), item.sourceHost, context)
                }
                PropertyRow(stringResource(R.string.downloads_prop_path), item.displayPath, context)
                PropertyRow(
                    stringResource(R.string.downloads_prop_resume),
                    stringResource(
                        if (item.segments.size > 1 || item.totalBytes > 0L) {
                            R.string.downloads_prop_resume_yes
                        } else {
                            R.string.downloads_prop_resume_no
                        }
                    ),
                    context,
                )
                PropertyRow(
                    stringResource(R.string.downloads_prop_size),
                    if (item.totalBytes > 0L) {
                        "${DownloadsFilterEngine.formatBytes(item.totalBytes)} (${item.totalBytes} bytes)"
                    } else {
                        stringResource(R.string.downloads_size_unknown)
                    },
                    context,
                )
                PropertyRow(
                    stringResource(R.string.downloads_prop_finished),
                    "${DownloadsFilterEngine.formatBytes(item.downloadedBytes)} (${item.downloadedBytes} bytes)",
                    context,
                )
                PropertyRow(
                    stringResource(R.string.downloads_prop_total_speed),
                    DownloadsFilterEngine.formatSpeed(item.speedBytesPerSec),
                    context,
                )
                PropertyRow(
                    stringResource(R.string.downloads_prop_speed),
                    DownloadsFilterEngine.formatSpeed(item.avgSpeedBytesPerSec),
                    context,
                )
                PropertyRow(stringResource(R.string.downloads_prop_date_added), dateText, context)

                ChecksumPropertyRow(
                    label = stringResource(R.string.downloads_prop_md5),
                    value = if (computingMd5) calculatingText else md5Result,
                    enabled = !computingMd5,
                    context = context,
                    onCalculate = {
                        computingMd5 = true
                        scope.launch {
                            md5Result = computeFileDigest(item.targetPath, "MD5") ?: missingText
                            computingMd5 = false
                        }
                    },
                )

                ChecksumPropertyRow(
                    label = stringResource(R.string.downloads_prop_sha256),
                    value = if (computingSha) calculatingText else sha256Result,
                    enabled = !computingSha,
                    context = context,
                    onCalculate = {
                        computingSha = true
                        scope.launch {
                            sha256Result = computeFileDigest(item.targetPath, "SHA-256") ?: missingText
                            computingSha = false
                        }
                    },
                )

                if (item.segments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    HorizontalDivider()
                    Text(
                        text = stringResource(R.string.downloads_details_segments_title, item.segments.size),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    item.segments.forEach { segment ->
                        SegmentProgressRow(segment)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.downloads_prop_close))
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    when (item.status) {
                        DownloadStatus.COMPLETED -> {
                            TextButton(onClick = onShare) {
                                Text(stringResource(R.string.downloads_action_share))
                            }
                            TextButton(onClick = onOpen) {
                                Text(stringResource(R.string.downloads_action_open))
                            }
                        }
                        DownloadStatus.RUNNING -> {
                            TextButton(onClick = onPause) {
                                Text(stringResource(R.string.downloads_action_pause))
                            }
                        }
                        else -> {
                            TextButton(onClick = onResume) {
                                Text(stringResource(R.string.downloads_action_resume))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String, context: Context) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = {
                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cb?.setPrimaryClip(ClipData.newPlainText(label, value))
            },
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_copy),
                contentDescription = stringResource(R.string.downloads_prop_copy),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ChecksumPropertyRow(
    label: String,
    value: String?,
    enabled: Boolean,
    context: Context,
    onCalculate: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(104.dp),
        )
        if (value == null) {
            OutlinedButton(onClick = onCalculate, enabled = enabled) {
                Text(stringResource(R.string.downloads_prop_calculate))
            }
        } else {
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = {
                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cb?.setPrimaryClip(ClipData.newPlainText(label, value))
                },
                modifier = Modifier.size(30.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = stringResource(R.string.downloads_prop_copy),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private suspend fun computeFileDigest(path: String, algorithm: String): String? =
    withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists()) return@withContext null
        try {
            val digest = MessageDigest.getInstance(algorithm)
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

@Composable
private fun SegmentProgressRow(segment: SegmentState) {
    val fraction = if (segment.length > 0L) {
        (segment.downloaded.toFloat() / segment.length.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (fraction * 100f).toInt()

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.downloads_details_segment_label, segment.index + 1),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = stringResource(
                    R.string.downloads_details_segment_range,
                    DownloadsFilterEngine.formatBytes(segment.start),
                    DownloadsFilterEngine.formatBytes(segment.end),
                    percent,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DetailKeyValue(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_action_dismiss))
            }
        }
    }
}

@Composable
private fun EmptyDownloadsState(
    tab: DownloadTab,
    hasFilters: Boolean,
    onClearFilters: () -> Unit,
) {
    val titleRes = when {
        hasFilters -> R.string.downloads_empty_filtered_title
        tab == DownloadTab.ACTIVE -> R.string.downloads_empty_active_title
        tab == DownloadTab.DONE -> R.string.downloads_empty_done_title
        else -> R.string.downloads_empty_title
    }
    val subtitleRes = when {
        hasFilters -> R.string.downloads_empty_filtered_subtitle
        tab == DownloadTab.ACTIVE -> R.string.downloads_empty_active_subtitle
        tab == DownloadTab.DONE -> R.string.downloads_empty_done_subtitle
        else -> R.string.downloads_empty_subtitle
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(R.drawable.ic_empty_inbox),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(92.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (!hasFilters && tab == DownloadTab.ALL) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.downloads_empty_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(24.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.downloads_empty_subtitle_end),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = stringResource(subtitleRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (hasFilters) {
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(
                    onClick = onClearFilters,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Text(stringResource(R.string.downloads_action_clear_filters))
                }
            }
        }
    }
}

@Composable
private fun RenameDownloadDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = { Text(stringResource(R.string.downloads_rename_title)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.downloads_rename_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank(),
            ) {
                Text(stringResource(R.string.downloads_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_action_cancel))
            }
        },
    )
}

@Composable
private fun RefreshLinkDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var url by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = { Text(stringResource(R.string.downloads_refresh_link_title)) },
        text = {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text(stringResource(R.string.downloads_refresh_link_label)) },
                singleLine = false,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(url) },
                enabled = url.startsWith("http://") || url.startsWith("https://"),
            ) {
                Text(stringResource(R.string.downloads_action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_action_cancel))
            }
        },
    )
}

@Composable
private fun DeleteDownloadsDialog(
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (Boolean) -> Unit,
) {
    var deleteFile by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(10.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        title = {
            Text(
                if (count == 1) {
                    stringResource(R.string.downloads_delete_title_single)
                } else {
                    stringResource(R.string.downloads_delete_title_multi, count)
                }
            )
        },
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Checkbox(
                    checked = deleteFile,
                    onCheckedChange = { deleteFile = it },
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.downloads_delete_file_checkbox),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(deleteFile) }) {
                Text(stringResource(R.string.downloads_action_delete))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.downloads_action_cancel))
            }
        },
    )
}

@Composable
private fun PauseBarsIcon() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(14.dp)
                .background(
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(1.5.dp),
                ),
        )
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(14.dp)
                .background(
                    color = MaterialTheme.colorScheme.onSurface,
                    shape = RoundedCornerShape(1.5.dp),
                ),
        )
    }
}

private fun toggleSelection(current: Set<String>, id: String): Set<String> =
    if (id in current) current - id else current + id

@Composable
private fun sortOrderLabel(order: DownloadSortOrder): String = stringResource(
    when (order) {
        DownloadSortOrder.NEWEST -> R.string.downloads_sort_newest
        DownloadSortOrder.OLDEST -> R.string.downloads_sort_oldest
        DownloadSortOrder.NAME_ASC -> R.string.downloads_sort_name
        DownloadSortOrder.SIZE_DESC -> R.string.downloads_sort_size
        DownloadSortOrder.PROGRESS_DESC -> R.string.downloads_sort_progress
    }
)

@Composable
private fun categoryLabel(category: DownloadCategory): String = stringResource(
    when (category) {
        DownloadCategory.ALL -> R.string.downloads_category_all
        DownloadCategory.VIDEO -> R.string.downloads_category_video
        DownloadCategory.AUDIO -> R.string.downloads_category_audio
        DownloadCategory.DOCUMENTS -> R.string.downloads_category_documents
        DownloadCategory.ARCHIVES -> R.string.downloads_category_archives
        DownloadCategory.APPS -> R.string.downloads_category_apps
        DownloadCategory.IMAGES -> R.string.downloads_category_images
        DownloadCategory.OTHER -> R.string.downloads_category_other
    }
)

@Composable
private fun statusLabel(status: DownloadStatus): String = stringResource(
    when (status) {
        DownloadStatus.QUEUED -> R.string.downloads_status_queued
        DownloadStatus.SCHEDULED -> R.string.downloads_status_scheduled
        DownloadStatus.WAITING_NETWORK -> R.string.downloads_status_waiting_network
        DownloadStatus.RUNNING -> R.string.downloads_status_running
        DownloadStatus.PAUSED -> R.string.downloads_status_paused
        DownloadStatus.COMPLETED -> R.string.downloads_status_completed
        DownloadStatus.FAILED -> R.string.downloads_status_failed
        DownloadStatus.CANCELLED -> R.string.downloads_status_cancelled
    }
)

private fun fileTypeIconRes(category: DownloadCategory): Int = when (category) {
    DownloadCategory.VIDEO -> R.drawable.ic_file_video
    DownloadCategory.AUDIO -> R.drawable.ic_file_audio
    DownloadCategory.IMAGES -> R.drawable.ic_file_image
    DownloadCategory.ARCHIVES -> R.drawable.ic_file_archive
    DownloadCategory.APPS -> R.drawable.ic_file_apk
    DownloadCategory.DOCUMENTS -> R.drawable.ic_file_doc
    DownloadCategory.ALL, DownloadCategory.OTHER -> R.drawable.ic_file_generic
}

private fun statusIcon(status: DownloadStatus) = when (status) {
    DownloadStatus.COMPLETED -> Icons.Default.Done
    DownloadStatus.FAILED -> Icons.Default.Warning
    DownloadStatus.RUNNING -> Icons.Default.PlayArrow
    DownloadStatus.QUEUED, DownloadStatus.SCHEDULED, DownloadStatus.WAITING_NETWORK -> Icons.Default.Refresh
    else -> Icons.Default.Info
}

@Composable
private fun statusTint(status: DownloadStatus) = when (status) {
    DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primary
    DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
    DownloadStatus.RUNNING -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenPreview() {
    val sample = listOf(
        DownloadItemUi(
            id = "1",
            fileName = "ubuntu-24.04-desktop-amd64.iso",
            sourceHost = "releases.ubuntu.com",
            targetPath = "/storage/emulated/0/Download/ubuntu.iso",
            status = DownloadStatus.RUNNING,
            downloadedBytes = 1_200_000_000L,
            totalBytes = 4_800_000_000L,
            speedBytesPerSec = 8_400_000L,
            avgSpeedBytesPerSec = 6_200_000L,
            segments = listOf(
                SegmentState(0, 0L, 1_199_999_999L, 600_000_000L),
                SegmentState(1, 1_200_000_000L, 2_399_999_999L, 400_000_000L),
                SegmentState(2, 2_400_000_000L, 3_599_999_999L, 200_000_000L),
                SegmentState(3, 3_600_000_000L, 4_799_999_999L, 0L),
            ),
        ),
        DownloadItemUi(
            id = "2",
            fileName = "sample_video_1080p.mkv",
            sourceHost = "example.com",
            targetPath = "/storage/emulated/0/Download/sample_video_1080p.mkv",
            status = DownloadStatus.COMPLETED,
            downloadedBytes = 640_000_000L,
            totalBytes = 640_000_000L,
        ),
    )
    val callbacks = DownloadsCallbacks(
        onOpen = {},
        onShare = {},
        onRename = { _, _ -> },
        onDelete = { _, _ -> },
        onPause = {},
        onResume = {},
        onPauseSelected = {},
        onResumeSelected = {},
        onCancelSelected = {},
    )
    MaterialTheme {
        DownloadsScreen(
            items = sample,
            callbacks = callbacks,
            onOpenBrowser = {},
            onAddDownload = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun DownloadsScreenEmptyPreview() {
    val callbacks = DownloadsCallbacks(
        onOpen = {},
        onShare = {},
        onRename = { _, _ -> },
        onDelete = { _, _ -> },
        onPause = {},
        onResume = {},
        onPauseSelected = {},
        onResumeSelected = {},
        onCancelSelected = {},
    )
    MaterialTheme {
        DownloadsScreen(
            items = emptyList(),
            callbacks = callbacks,
            onOpenBrowser = {},
            onAddDownload = {},
        )
    }
}

