package code.bot.bdm.download

import android.content.Context
import code.bot.bdm.core.download.DownloadDefaults
import code.bot.bdm.core.download.DownloadStatus
import code.bot.bdm.core.download.QueueSettings
import code.bot.bdm.core.download.QueuedDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.URLDecoder
import java.net.URLEncoder
import androidx.core.content.edit

class DownloadQueueStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    suspend fun loadSettings(): QueueSettings = withContext(Dispatchers.IO) {
        mutex.withLock {
            val maxActive = prefs.getInt(KEY_MAX_ACTIVE, QueueSettings.DEFAULT_MAX_ACTIVE)
                .coerceIn(QueueSettings.MIN_MAX_ACTIVE, QueueSettings.MAX_MAX_ACTIVE)
            val wifiOnly = prefs.getBoolean(KEY_WIFI_ONLY, false)
            val speedLimit = prefs.getLong(KEY_SPEED_LIMIT, 0L).coerceAtLeast(0L)
            QueueSettings(
                maxActiveDownloads = maxActive,
                wifiOnly = wifiOnly,
                speedLimitBytesPerSec = speedLimit,
            )
        }
    }

    suspend fun saveSettings(settings: QueueSettings): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            prefs.edit()
                .putInt(KEY_MAX_ACTIVE, settings.maxActiveDownloads)
                .putBoolean(KEY_WIFI_ONLY, settings.wifiOnly)
                .putLong(KEY_SPEED_LIMIT, settings.speedLimitBytesPerSec)
                .commit()
        }
    }

    suspend fun loadItems(): List<QueuedDownload> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val raw = prefs.getString(KEY_QUEUE_ITEMS, null) ?: return@withLock emptyList()
            raw.lineSequence()
                .map { it.trimEnd('\r') }
                .filter { it.isNotEmpty() }
                .mapNotNull(::decodeItem)
                .toList()
        }
    }

    suspend fun saveItems(items: List<QueuedDownload>): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            val encoded = items.joinToString("\n", transform = ::encodeItem)
            prefs.edit(commit = true) { putString(KEY_QUEUE_ITEMS, encoded) }
        }
    }

    private fun encodeItem(item: QueuedDownload): String {
        val fields = listOf(
            encode(item.id),
            encode(item.url),
            encode(item.targetPath),
            encode(item.fileName),
            item.connections.toString(),
            item.status.name,
            item.downloadedBytes.toString(),
            item.totalBytes.toString(),
            item.scheduledAtEpochMs?.toString().orEmpty(),
            item.createdAtEpochMs.toString(),
            encode(item.errorMessage.orEmpty()),
        )
        return fields.joinToString("\t")
    }

    private fun decodeItem(line: String): QueuedDownload? = runCatching {
        val parts = line.split('\t')
        if (parts.size < 10) return null
        val status = runCatching { DownloadStatus.valueOf(parts[5]) }.getOrNull() ?: return null
        val connections = parts[4].toIntOrNull()
            ?.coerceIn(DownloadDefaults.MIN_CONNECTIONS, DownloadDefaults.MAX_CONNECTIONS)
            ?: DownloadDefaults.DEFAULT_CONNECTIONS
        QueuedDownload(
            id = decode(parts[0]),
            url = decode(parts[1]),
            targetPath = decode(parts[2]),
            fileName = decode(parts[3]),
            connections = connections,
            status = status,
            downloadedBytes = parts[6].toLongOrNull() ?: 0L,
            totalBytes = parts[7].toLongOrNull() ?: -1L,
            scheduledAtEpochMs = parts[8].ifEmpty { null }?.toLongOrNull(),
            createdAtEpochMs = parts[9].toLongOrNull() ?: 0L,
            errorMessage = parts.getOrNull(10)?.let { decode(it).ifEmpty { null } },
        )
    }.getOrNull()

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())
    private fun decode(value: String): String = URLDecoder.decode(value, Charsets.UTF_8.name())

    private companion object {
        const val PREFS_NAME = "bdm_download_queue"
        const val KEY_MAX_ACTIVE = "max_active_downloads"
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_SPEED_LIMIT = "speed_limit_bps"
        const val KEY_QUEUE_ITEMS = "queue_items_tsv"
    }
}

