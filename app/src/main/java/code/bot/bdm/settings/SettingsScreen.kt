package code.bot.bdm.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import code.bot.bdm.R
import code.bot.bdm.core.download.DownloadDefaults
import code.bot.bdm.core.download.QueueSettings
import code.bot.bdm.ui.theme.PalettePreviewColors
import code.bot.bdm.ui.theme.SharpSlider
import code.bot.bdm.ui.theme.ThemePalettePreviews
import kotlin.math.roundToInt
import androidx.core.net.toUri
import code.bot.bdm.ui.theme.BDMTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    statusMessage: String?,
    onUpdateSettings: (AppSettings) -> Unit,
    onPickFolder: () -> Unit,
    onClearBrowserData: () -> Unit,
    onAddBrowserShortcut: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onManageAdblockFilters: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var speedLimitText by remember(settings.speedLimitBytesPerSec) {
        mutableStateOf((settings.speedLimitBytesPerSec / 1024L).toString())
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!statusMessage.isNullOrBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            SectionLabel(stringResource(R.string.settings_theme_palette_label))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ThemePalettePreviews.forEach { swatch ->
                            val isSelected = !settings.dynamicColor && settings.themePalette == swatch.palette
                            PaletteCard(
                                colors = swatch,
                                label = paletteDisplayName(swatch.palette),
                                selected = isSelected,
                                onClick = {
                                    onUpdateSettings(
                                        settings.copy(
                                            themePalette = swatch.palette,
                                            dynamicColor = false,
                                        ),
                                    )
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ThemePalettePreviews.forEach { swatch ->
                            val isSelected = !settings.dynamicColor && settings.themePalette == swatch.palette
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 8.dp else 5.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant,
                                    ),
                            )
                        }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                GroupedCard {
                    SwitchSettingRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        subtitle = stringResource(R.string.settings_dynamic_color_subtitle),
                        checked = settings.dynamicColor,
                        onCheckedChange = { checked -> onUpdateSettings(settings.copy(dynamicColor = checked)) },
                    )
                }
            }

            SectionLabel(stringResource(R.string.settings_theme_label))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val modes = listOf(
                        AppThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                        AppThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        AppThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                    )
                    modes.forEach { (mode, label) ->
                        val isSelected = settings.themeMode == mode
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.surfaceContainerLowest
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                )
                                .clickable { onUpdateSettings(settings.copy(themeMode = mode)) },
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_downloads))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StackedItemCard(shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = stringResource(R.string.settings_download_folder),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = FolderPathFormatter.toDisplayPath(
                            settings.downloadFolderUri,
                            stringResource(R.string.settings_download_folder_default),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(onClick = onPickFolder, shape = RoundedCornerShape(6.dp)) {
                        Text(stringResource(R.string.settings_choose_folder))
                    }
                }
                StackedItemCard(shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = if (settings.connectionsPerDownload == DownloadDefaults.DEFAULT_CONNECTIONS) {
                            stringResource(R.string.settings_connections_recommended, settings.connectionsPerDownload)
                        } else {
                            stringResource(R.string.settings_connections_label, settings.connectionsPerDownload)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    SharpSlider(
                        value = settings.connectionsPerDownload,
                        onValueChange = { value ->
                            onUpdateSettings(settings.copy(connectionsPerDownload = value.coerceIn(1, 16)))
                        },
                        range = 1..16,
                    )
                }
                StackedItemCard(shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = if (settings.maxActiveDownloads == QueueSettings.DEFAULT_MAX_ACTIVE) {
                            stringResource(R.string.settings_queue_size_recommended, settings.maxActiveDownloads)
                        } else {
                            stringResource(R.string.settings_queue_size_label, settings.maxActiveDownloads)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    SharpSlider(
                        value = settings.maxActiveDownloads,
                        onValueChange = { value ->
                            onUpdateSettings(settings.copy(maxActiveDownloads = value.coerceIn(1, 8)))
                        },
                        range = 1..8,
                    )
                }
                StackedItemCard(shape = RoundedCornerShape(4.dp)) {
                    Text(
                        text = if (settings.maxAutoRetries == AppSettings.DEFAULT_MAX_AUTO_RETRIES) {
                            stringResource(R.string.settings_auto_retries_recommended, settings.maxAutoRetries)
                        } else {
                            stringResource(R.string.settings_auto_retries_label, settings.maxAutoRetries)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    SharpSlider(
                        value = settings.maxAutoRetries,
                        onValueChange = { value ->
                            onUpdateSettings(
                                settings.copy(
                                    maxAutoRetries = value.coerceIn(
                                        AppSettings.MIN_AUTO_RETRIES,
                                        AppSettings.MAX_AUTO_RETRIES,
                                    ),
                                ),
                            )
                        },
                        range = AppSettings.MIN_AUTO_RETRIES..AppSettings.MAX_AUTO_RETRIES,
                    )
                }
            }

            SectionLabel(stringResource(R.string.settings_section_network))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StackedItemCard(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)) {
                    SwitchSettingRow(
                        title = stringResource(R.string.settings_wifi_only),
                        subtitle = stringResource(R.string.settings_wifi_only_subtitle),
                        checked = settings.wifiOnly,
                        onCheckedChange = { checked -> onUpdateSettings(settings.copy(wifiOnly = checked)) },
                    )
                }
                StackedItemCard(shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = speedLimitText,
                            onValueChange = { input -> speedLimitText = input.filter { it.isDigit() } },
                            label = { Text(stringResource(R.string.settings_speed_limit_label)) },
                            singleLine = true,
                            shape = RoundedCornerShape(6.dp),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val kb = speedLimitText.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                                onUpdateSettings(settings.copy(speedLimitBytesPerSec = kb * 1024L))
                            },
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(stringResource(R.string.settings_speed_limit_apply))
                        }
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_privacy))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StackedItemCard(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)) {
                    SwitchSettingRow(
                        title = stringResource(R.string.settings_adblock_enabled),
                        subtitle = stringResource(R.string.settings_adblock_subtitle),
                        checked = settings.adblockEnabled,
                        onCheckedChange = { checked -> onUpdateSettings(settings.copy(adblockEnabled = checked)) },
                    )
                }
                StackedItemCard(shape = RoundedCornerShape(6.dp)) {
                    OutlinedButton(
                        onClick = onManageAdblockFilters,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.settings_manage_adblock_filters))
                    }
                }
                StackedItemCard(shape = RoundedCornerShape(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = onClearBrowserData,
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(stringResource(R.string.settings_clear_browser_data), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                StackedItemCard(shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)) {
                    OutlinedButton(
                        onClick = onAddBrowserShortcut,
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.settings_add_browser_shortcut))
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_backup))
            GroupedCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onExportBackup, shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_backup_export))
                    }
                    OutlinedButton(onClick = onImportBackup, shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_backup_import))
                    }
                }
            }

            val sponsorsUrl = stringResource(R.string.settings_support_github_sponsors_url)
            val paypalUrl = stringResource(R.string.settings_support_paypal_url)
            val coffeeUrl = stringResource(R.string.settings_support_coffee_url)
            val kofiUrl = stringResource(R.string.settings_support_kofi_url)
            val upiUrl = stringResource(R.string.settings_support_upi_url)
            SectionLabel(stringResource(R.string.settings_section_support))
            GroupedCard {
                Text(
                    text = stringResource(R.string.settings_support_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(sponsorsUrl)))
                        }
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_brand_github),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_support_github_sponsors))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(paypalUrl)))
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_brand_paypal),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_support_paypal), maxLines = 1)
                    }
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(coffeeUrl)))
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_brand_coffee),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_support_coffee), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(kofiUrl)))
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_brand_kofi),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_support_kofi), maxLines = 1)
                    }
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upiUrl)))
                            }
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_brand_upi),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_support_upi), maxLines = 1)
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_battery))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                StackedItemCard(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 6.dp)) {
                    Text(
                        text = stringResource(R.string.settings_battery_intro),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BatteryVendorGuide(
                        vendor = stringResource(R.string.settings_battery_xiaomi_title),
                        steps = stringResource(R.string.settings_battery_xiaomi_steps),
                    )
                    BatteryVendorGuide(
                        vendor = stringResource(R.string.settings_battery_vivo_title),
                        steps = stringResource(R.string.settings_battery_vivo_steps),
                    )
                    BatteryVendorGuide(
                        vendor = stringResource(R.string.settings_battery_oppo_title),
                        steps = stringResource(R.string.settings_battery_oppo_steps),
                    )
                    BatteryVendorGuide(
                        vendor = stringResource(R.string.settings_battery_samsung_title),
                        steps = stringResource(R.string.settings_battery_samsung_steps),
                    )
                }
                StackedItemCard(shape = RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)) {
                    OutlinedButton(onClick = onOpenBatterySettings, shape = RoundedCornerShape(6.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_battery_open_settings))
                    }
                }
            }

            SectionLabel(stringResource(R.string.settings_section_credits))
            GroupedCard {
                Text(
                    text = stringResource(R.string.settings_credits_lists),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val repoUrl = stringResource(R.string.settings_about_repo_url)
            val devUrl = stringResource(R.string.settings_about_dev_url)
            SectionLabel(stringResource(R.string.settings_section_about))
            GroupedCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ziplane_logo),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(R.string.settings_about_version),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = stringResource(R.string.settings_about_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.settings_about_license),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_about_dev_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = devUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, devUrl.toUri()))
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_about_open_repo))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_about_repo_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = repoUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        shape = RoundedCornerShape(6.dp),
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, repoUrl.toUri()))
                            }
                        },
                    ) {
                        Text(stringResource(R.string.settings_about_open_repo))
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun GroupedCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun StackedItemCard(
    shape: RoundedCornerShape,
    content: @Composable () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun PaletteCard(
    colors: PalettePreviewColors,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(62.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(8.dp),
                ),
        ) {
            Canvas(modifier = Modifier.size(42.dp).clip(CircleShape)) {
                val s = Size(size.width, size.height)
                drawArc(colors.primary, 180f, 180f, true, Offset.Zero, s)
                drawArc(colors.secondary, 90f, 90f, true, Offset.Zero, s)
                drawArc(colors.tertiary, 0f, 90f, true, Offset.Zero, s)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun paletteDisplayName(palette: ThemePalette): String = when (palette) {
    ThemePalette.INDIGO -> "Ocean Blue"
    ThemePalette.FOREST -> "Emerald Green"
    ThemePalette.TEAL -> "Mint Sage"
    ThemePalette.OCEAN_TEAL -> "Ocean Teal"
    ThemePalette.ROSE -> "Spider Blue"
    ThemePalette.AMBER -> "Warm Amber"
    ThemePalette.SLATE -> "Deep Forest"
    ThemePalette.NOIR -> "Noir B&W"
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BatteryVendorGuide(vendor: String, steps: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = vendor,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = steps,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    BDMTheme(darkTheme = true, dynamicColor = false, palette = ThemePalette.NOIR) {
        SettingsScreen(
            settings = AppSettings(),
            statusMessage = null,
            onUpdateSettings = {},
            onPickFolder = {},
            onClearBrowserData = {},
            onAddBrowserShortcut = {},
            onExportBackup = {},
            onImportBackup = {},
            onOpenBatterySettings = {},
            onManageAdblockFilters = {},
        )
    }
}
