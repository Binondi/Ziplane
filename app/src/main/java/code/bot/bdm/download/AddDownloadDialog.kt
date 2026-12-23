package code.bot.bdm.download

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.StatFs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import code.bot.bdm.R
import code.bot.bdm.core.download.CategoryFolderResolver
import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.HttpFileInfoProber
import code.bot.bdm.ui.theme.BDMTheme
import code.bot.bdm.ui.theme.SharpSlider
import java.io.File
import java.util.Locale

data class PendingDownloadInfo(
    val url: String,
    val suggestedFileName: String,
    val sizeBytes: Long = -1L,
    val headers: Map<String, String> = emptyMap(),
    val savePathDisplay: String,
    val defaultConnections: Int = 8,
    val defaultWifiOnly: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDownloadDialog(
    info: PendingDownloadInfo,
    storageProbeDir: File,
    onPickFolder: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (url: String, fileName: String, connections: Int, wifiOnly: Boolean, startNow: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val initialResolvedName = remember(info.suggestedFileName, info.url) {
        val suggested = FileNameSanitizer.sanitize(info.suggestedFileName)
        val urlName = HttpFileInfoProber.extractFileNameFromUrl(info.url)
        if (!urlName.isNullOrBlank() &&
            (suggested.endsWith(".bin", ignoreCase = true) || !suggested.contains('.') || urlName.length > suggested.length)
        ) {
            urlName
        } else {
            suggested
        }
    }
    val initialBase = remember(initialResolvedName) {
        val dot = initialResolvedName.lastIndexOf('.')
        if (dot > 0) initialResolvedName.substring(0, dot) else initialResolvedName
    }
    val initialExt = remember(initialResolvedName) {
        val dot = initialResolvedName.lastIndexOf('.')
        if (dot > 0 && dot < initialResolvedName.lastIndex) initialResolvedName.substring(dot + 1) else ""
    }

    var editableUrl by remember(info.url) { mutableStateOf(info.url) }
    var isEditingUrl by remember { mutableStateOf(false) }
    var baseName by remember(info.suggestedFileName) { mutableStateOf(initialBase) }
    var extension by remember(info.suggestedFileName) { mutableStateOf(initialExt) }
    var userEditedName by remember(info.url) { mutableStateOf(false) }
    var resolvedSizeBytes by remember(info.url, info.sizeBytes) { mutableLongStateOf(info.sizeBytes) }
    var wifiOnly by remember(info.defaultWifiOnly) { mutableStateOf(info.defaultWifiOnly) }
    var connections by remember(info.defaultConnections) { mutableIntStateOf(info.defaultConnections.coerceIn(1, 16)) }

    LaunchedEffect(info.url) {
        val probed = HttpFileInfoProber().probe(info.url, info.headers) ?: return@LaunchedEffect
        probed.sizeBytes?.let { size ->
            if (size > 0L) resolvedSizeBytes = size
        }
        if (!userEditedName && !probed.fileName.isNullOrBlank()) {
            val clean = FileNameSanitizer.sanitize(probed.fileName)
            val dot = clean.lastIndexOf('.')
            if (dot > 0 && dot < clean.lastIndex) {
                baseName = clean.substring(0, dot)
                extension = clean.substring(dot + 1)
            } else {
                baseName = clean
                val guessedExt = HttpFileInfoProber.extensionFromMime(probed.mimeType)
                if (!guessedExt.isNullOrBlank()) {
                    extension = guessedExt
                }
            }
        } else if (!userEditedName && (extension.isBlank() || extension.equals("bin", ignoreCase = true))) {
            val guessedExt = HttpFileInfoProber.extensionFromMime(probed.mimeType)
            if (!guessedExt.isNullOrBlank()) {
                extension = guessedExt
            }
        }
    }

    val storageText = remember(storageProbeDir) {
        readStorageSummary(storageProbeDir)
    }

    val combinedFileName = remember(baseName, extension) {
        val raw = if (extension.isNotBlank()) "${baseName.trim()}.${extension.trim().trimStart('.')}" else baseName.trim()
        FileNameSanitizer.sanitize(raw)
    }
    val categorySubfolder = remember(combinedFileName) {
        CategoryFolderResolver.folderNameFor(combinedFileName)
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = stringResource(R.string.add_download_title),
                style = MaterialTheme.typography.headlineSmall,
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.add_download_link_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = {
                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cb?.setPrimaryClip(ClipData.newPlainText("url", editableUrl))
                    },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = stringResource(R.string.add_download_copy),
                    )
                }
                IconButton(
                    onClick = {
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, editableUrl)
                        }
                        context.startActivity(Intent.createChooser(share, context.getString(R.string.add_download_share)))
                    },
                ) {
                    Icon(Icons.Default.Share, contentDescription = stringResource(R.string.add_download_share))
                }
            }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (isEditingUrl) {
                        OutlinedTextField(
                            value = editableUrl,
                            onValueChange = { editableUrl = it },
                            singleLine = false,
                            maxLines = 3,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Text(
                            text = editableUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    IconButton(onClick = { isEditingUrl = !isEditingUrl }) {
                        Icon(
                            Icons.Default.Edit,
                            contentDescription = stringResource(R.string.add_download_edit_url),
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.add_download_save_as),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = baseName,
                        onValueChange = {
                            userEditedName = true
                            baseName = it
                        },
                        singleLine = true,
                        modifier = Modifier.weight(3f),
                    )
                    OutlinedTextField(
                        value = extension,
                        onValueChange = {
                            userEditedName = true
                            extension = it
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                val sizeLine = if (resolvedSizeBytes > 0L) {
                    "${formatBytesHuman(resolvedSizeBytes)} ($resolvedSizeBytes bytes)"
                } else {
                    stringResource(R.string.add_download_size_unknown)
                }
                Text(
                    text = sizeLine,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )

                if (storageText != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.add_download_storage, storageText),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.add_download_path_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${info.savePathDisplay.trimEnd('/')}/$categorySubfolder",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = onPickFolder,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Text(stringResource(R.string.settings_choose_folder))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings_wifi_only),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Text(
                    text = if (connections == code.bot.bdm.core.download.DownloadDefaults.DEFAULT_CONNECTIONS) {
                        stringResource(R.string.settings_connections_recommended, connections)
                    } else {
                        stringResource(R.string.settings_connections_label, connections)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SharpSlider(
                    value = connections,
                    onValueChange = { connections = it.coerceIn(1, 16) },
                    range = 1..16,
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onConfirm(editableUrl.trim(), combinedFileName, connections, wifiOnly, false) },
                        enabled = editableUrl.isNotBlank() && baseName.isNotBlank(),
                    ) {
                        Text(stringResource(R.string.add_download_add))
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.add_download_cancel))
                        }
                        Button(
                            onClick = { onConfirm(editableUrl.trim(), combinedFileName, connections, wifiOnly, true) },
                            enabled = editableUrl.isNotBlank() && baseName.isNotBlank(),
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.add_download_start),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
    }
}

private fun readStorageSummary(dir: File): String? {
    return try {
        val target = if (dir.exists()) dir else dir.parentFile ?: return null
        val stat = StatFs(target.absolutePath)
        val freeBytes = stat.availableBytes
        val totalBytes = stat.totalBytes
        val pct = if (totalBytes > 0L) (freeBytes * 100.0) / totalBytes else 0.0
        "${formatBytesHuman(freeBytes)} / ${formatBytesHuman(totalBytes)} (${String.format(Locale.US, "%.1f%%", pct)} free)"
    } catch (_: Exception) {
        null
    }
}

private fun formatBytesHuman(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0

    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0

    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0

    return String.format(Locale.US, "%.2f GB", gb)
}

@Preview(showBackground = true)
@Composable
private fun AddDownloadDialogPreview() {
    BDMTheme(
        darkTheme = true,
        dynamicColor = false,
        palette = code.bot.bdm.settings.ThemePalette.NOIR,
    ) {
        AddDownloadDialog(
            info = PendingDownloadInfo(
                url = "https://example.com/files/sample-video-1080p.mkv",
                suggestedFileName = "sample-video-1080p.mkv",
                sizeBytes = 640_000_000L,
                savePathDisplay = "Internal storage/Download/Ziplane",
            ),
            storageProbeDir = File("."),
            onPickFolder = {},
            onDismiss = {},
            onConfirm = { _, _, _, _, _ -> },
        )
    }
}

