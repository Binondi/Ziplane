package code.bot.bdm.settings

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import code.bot.bdm.R
import code.bot.bdm.core.adblock.AdblockEngine
import code.bot.bdm.core.adblock.BuiltInFilterLists
import code.bot.bdm.core.adblock.FilterListManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val ADBLOCK_PREFS = "bdm_adblock_prefs"
private const val KEY_MANUAL_ENABLED = "manual_enabled"
private const val KEY_DISABLED_LIST_IDS = "disabled_list_ids"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdblockFiltersScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences(ADBLOCK_PREFS, Context.MODE_PRIVATE) }
    val engine = remember { AdblockEngine() }
    val manager = remember(context) {
        FilterListManager(File(context.filesDir, "adblock_lists"), engine)
    }

    BackHandler(onBack = onBack)

    var lists by remember { mutableStateOf(BuiltInFilterLists.defaults) }
    var manualEnabled by remember { mutableStateOf(prefs.getBoolean(KEY_MANUAL_ENABLED, true)) }
    var manualText by remember { mutableStateOf("") }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isUpdating by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val disabledIds = prefs.getStringSet(KEY_DISABLED_LIST_IDS, emptySet()).orEmpty()
        withContext(Dispatchers.IO) {
            BuiltInFilterLists.defaults.forEach { src ->
                val enabled = if (src.id in disabledIds) false else src.enabled
                manager.setListEnabled(src.id, enabled)
            }
            manager.manualFiltersEnabled = manualEnabled
            manualText = manager.loadManualFilters()
        }
        lists = manager.getLists()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.adblock_filters_title),
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.adblock_filters_back),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isUpdating,
                        onClick = {
                            isUpdating = true
                            statusText = context.getString(R.string.adblock_filters_updating)
                            scope.launch {
                                val res = manager.updateAllLists()
                                statusText = context.getString(
                                    R.string.adblock_filters_updated_summary,
                                    res.updatedIds.size,
                                    res.totalRulesLoaded,
                                )
                                isUpdating = false
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.adblock_filters_update_all),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!statusText.isNullOrBlank()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = statusText.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.adblock_manual_filters_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = stringResource(R.string.adblock_manual_filters_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = manualEnabled,
                                onCheckedChange = { checked ->
                                    manualEnabled = checked
                                    manager.manualFiltersEnabled = checked
                                    prefs.edit { putBoolean(KEY_MANUAL_ENABLED, checked) }
                                },
                            )
                        }
                        OutlinedTextField(
                            value = manualText,
                            onValueChange = { manualText = it },
                            label = { Text(stringResource(R.string.adblock_manual_filters_hint)) },
                            minLines = 3,
                            maxLines = 6,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                scope.launch {
                                    val count = manager.saveManualFilters(manualText)
                                    statusText = context.getString(R.string.adblock_manual_filters_saved, count)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(stringResource(R.string.adblock_manual_filters_save))
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.adblock_builtin_lists_header, lists.count { it.enabled }, lists.size),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                )
            }

            items(lists, key = { it.id }) { source ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = source.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = source.license,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = source.enabled,
                            onCheckedChange = { checked ->
                                manager.setListEnabled(source.id, checked)
                                val currentLists = manager.getLists()
                                lists = currentLists
                                val disabled = currentLists.filterNot { it.enabled }.map { it.id }.toSet()
                                prefs.edit { putStringSet(KEY_DISABLED_LIST_IDS, disabled) }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AdblockFiltersScreenPreview() {
    code.bot.bdm.ui.theme.BDMTheme(darkTheme = true, dynamicColor = false, palette = ThemePalette.NOIR) {
        AdblockFiltersScreen(onBack = {})
    }
}

