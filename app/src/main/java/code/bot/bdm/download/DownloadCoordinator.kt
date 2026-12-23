package code.bot.bdm.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.util.Log
import android.webkit.MimeTypeMap
import android.widget.Toast
import code.bot.bdm.R
import code.bot.bdm.core.download.BandwidthLimiter
import code.bot.bdm.core.download.CategoryFolderResolver
import code.bot.bdm.core.download.DownloadDefaults
import code.bot.bdm.core.download.DownloadQueuePlanner
import code.bot.bdm.core.download.DownloadRequest
import code.bot.bdm.core.download.DownloadStatus
import code.bot.bdm.core.download.FileNameSanitizer
import code.bot.bdm.core.download.FileSegmentProgressStore
import code.bot.bdm.core.download.HlsDownloader
import code.bot.bdm.core.download.MediaPolicy
import code.bot.bdm.core.download.QueueSettings
import code.bot.bdm.core.download.QueuedDownload
import code.bot.bdm.core.download.SegmentState
import code.bot.bdm.core.download.SegmentedDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DownloadCoordinator private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueStore = DownloadQueueStore(appContext)
    private val notificationHelper = DownloadNotificationHelper(appContext)
    private val progressStore = FileSegmentProgressStore(File(appContext.filesDir, "segment_progress"))
    private val downloader = SegmentedDownloader()
    private val hlsDownloader = HlsDownloader()
    private val bandwidthLimiter = BandwidthLimiter()

    private val stateMutex = Mutex()
    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _items = MutableStateFlow<List<QueuedDownload>>(emptyList())
    val items: StateFlow<List<QueuedDownload>> = _items.asStateFlow()

    private val _settings = MutableStateFlow(QueueSettings())
    val settings: StateFlow<QueueSettings> = _settings.asStateFlow()

    private val _segmentSnapshots = MutableStateFlow<Map<String, List<SegmentState>>>(emptyMap())
    val segmentSnapshots: StateFlow<Map<String, List<SegmentState>>> = _segmentSnapshots.asStateFlow()

    private val _speedById = MutableStateFlow<Map<String, Long>>(emptyMap())
    val speedById: StateFlow<Map<String, Long>> = _speedById.asStateFlow()

    private val _avgSpeedById = MutableStateFlow<Map<String, Long>>(emptyMap())
    val avgSpeedById: StateFlow<Map<String, Long>> = _avgSpeedById.asStateFlow()

    private val requestHeadersById = ConcurrentHashMap<String, Map<String, String>>()
    private val retryCountById = ConcurrentHashMap<String, Int>()

    @Volatile
    private var maxAutoRetries: Int = 3

    fun setMaxAutoRetries(value: Int) {
        maxAutoRetries = value.coerceIn(0, 10)
    }

    @Volatile
    private var preferredFolderUri: String = ""

    fun setPreferredFolderUri(folderUri: String) {
        preferredFolderUri = folderUri
    }

    @Volatile
    private var initialized = false

    @Volatile
    private var onIdleCallback: (() -> Unit)? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            scope.launch {
                ensureInitialized()
                evaluateQueue(triggerExecution = true, fromBackground = true)
            }
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            scope.launch {
                ensureInitialized()
                handleConnectivityPolicyChange()
            }
        }

        override fun onLost(network: Network) {
            scope.launch {
                ensureInitialized()
                handleConnectivityPolicyChange()
            }
        }
    }

    fun startMonitoring() {
        notificationHelper.ensureChannel()
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            connectivityManager.registerNetworkCallback(request, networkCallback)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Failed to register network callback", e)
        }
        scope.launch { ensureInitialized() }
    }

    fun setOnIdleCallback(callback: (() -> Unit)?) {
        onIdleCallback = callback
    }

    suspend fun ensureInitialized() {
        if (initialized) return
        stateMutex.withLock {
            if (initialized) return
            val loadedSettings = queueStore.loadSettings()
            val loadedItems = queueStore.loadItems().map { item ->
                if (item.status == DownloadStatus.RUNNING && !activeJobs.containsKey(item.id)) {
                    item.copy(status = DownloadStatus.QUEUED)
                } else {
                    item
                }
            }
            _settings.value = loadedSettings
            bandwidthLimiter.bytesPerSecond = loadedSettings.speedLimitBytesPerSec
            _items.value = loadedItems
            queueStore.saveItems(loadedItems)
            initialized = true
        }
    }

    suspend fun enqueue(
        url: String,
        targetDirectory: File,
        suggestedFileName: String?,
        connections: Int = DownloadDefaults.DEFAULT_CONNECTIONS,
        scheduledAtEpochMs: Long? = null,
        headers: Map<String, String> = emptyMap(),
    ): QueuedDownload {
        ensureInitialized()
        MediaPolicy.assertAllowedUrl(url)
        val safeName = FileNameSanitizer.sanitize(suggestedFileName)
        val safeConnections = connections.coerceIn(
            DownloadDefaults.MIN_CONNECTIONS,
            DownloadDefaults.MAX_CONNECTIONS,
        )
        val now = System.currentTimeMillis()
        val initialStatus = if (scheduledAtEpochMs != null && scheduledAtEpochMs > now) {
            DownloadStatus.SCHEDULED
        } else {
            DownloadStatus.QUEUED
        }

        val item = QueuedDownload(
            id = UUID.randomUUID().toString(),
            url = url,
            targetPath = File(targetDirectory, safeName).absolutePath,
            fileName = safeName,
            connections = safeConnections,
            status = initialStatus,
            scheduledAtEpochMs = scheduledAtEpochMs,
            createdAtEpochMs = now,
        )

        if (headers.isNotEmpty()) {
            requestHeadersById[item.id] = headers
        }

        stateMutex.withLock {
            val updated = _items.value + item
            _items.value = updated
            queueStore.saveItems(updated)
        }

        if (initialStatus == DownloadStatus.SCHEDULED && scheduledAtEpochMs != null) {
            DownloadScheduler.scheduleDeferredRun(appContext, scheduledAtEpochMs, _settings.value)
        } else {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.download_started_toast),
                    Toast.LENGTH_SHORT,
                ).show()
            }
            DownloadScheduler.startDownloads(appContext, _settings.value, fromBackground = false)
        }
        return item
    }

    suspend fun updateSettings(newSettings: QueueSettings) {
        ensureInitialized()
        stateMutex.withLock {
            _settings.value = newSettings
            bandwidthLimiter.bytesPerSecond = newSettings.speedLimitBytesPerSec
            queueStore.saveSettings(newSettings)
        }
        handleConnectivityPolicyChange()
        evaluateQueue(triggerExecution = false, fromBackground = false)
    }

    suspend fun pauseDownload(downloadId: String) {
        ensureInitialized()
        val job = activeJobs.remove(downloadId)
        updateItem(downloadId) { item ->
            item.copy(status = DownloadStatus.PAUSED, errorMessage = null)
        }?.let { notificationHelper.notifyItem(it) }
        job?.cancel()
        notifyIfIdle()
    }

    suspend fun cancelDownload(downloadId: String) {
        ensureInitialized()
        val job = activeJobs.remove(downloadId)
        job?.cancel()
        requestHeadersById.remove(downloadId)
        val updated = updateItem(downloadId) { item ->
            item.copy(status = DownloadStatus.CANCELLED, errorMessage = null)
        }
        if (updated != null) {
            progressStore.clear(updated.targetPath)
            notificationHelper.cancelItemNotification(downloadId)
        }
        notifyIfIdle()
    }

    suspend fun resumeDownload(downloadId: String) {
        ensureInitialized()
        updateItem(downloadId) { item ->
            if (item.status == DownloadStatus.PAUSED ||
                item.status == DownloadStatus.FAILED ||
                item.status == DownloadStatus.WAITING_NETWORK ||
                item.status == DownloadStatus.CANCELLED
            ) {
                item.copy(status = DownloadStatus.QUEUED, errorMessage = null)
            } else {
                item
            }
        }
        DownloadScheduler.startDownloads(appContext, _settings.value, fromBackground = false)
    }

    suspend fun redownload(downloadId: String) {
        ensureInitialized()
        activeJobs.remove(downloadId)?.cancel()
        val updated = updateItem(downloadId) { item ->
            item.copy(
                status = DownloadStatus.QUEUED,
                downloadedBytes = 0L,
                errorMessage = null,
            )
        }
        if (updated != null) {
            progressStore.clear(updated.targetPath)
            val file = File(updated.targetPath)
            if (file.exists()) {
                file.delete()
            }
        }
        _segmentSnapshots.value = _segmentSnapshots.value - downloadId
        _speedById.value = _speedById.value - downloadId
        _avgSpeedById.value = _avgSpeedById.value - downloadId
        retryCountById.remove(downloadId)
        DownloadScheduler.startDownloads(appContext, _settings.value, fromBackground = false)
    }

    suspend fun refreshDownloadLink(downloadId: String, newUrl: String) {
        ensureInitialized()
        if (MediaPolicy.isYouTubeUrl(newUrl)) return
        updateItem(downloadId) { item ->
            item.copy(
                url = newUrl,
                status = DownloadStatus.QUEUED,
                errorMessage = null,
            )
        }
        DownloadScheduler.startDownloads(appContext, _settings.value, fromBackground = false)
    }

    suspend fun renameDownload(downloadId: String, newName: String): Boolean {
        ensureInitialized()
        val safeName = FileNameSanitizer.sanitize(newName)
        var renamed = false
        val targetItem = _items.value.firstOrNull { it.id == downloadId } ?: return false
        val oldFile = File(targetItem.targetPath)
        val parent = oldFile.parentFile ?: return false
        val newFile = File(parent, safeName)

        if (oldFile.exists() && oldFile.absolutePath != newFile.absolutePath) {
            if (!oldFile.renameTo(newFile)) {
                return false
            }
        }

        updateItem(downloadId) { item ->
            renamed = true
            item.copy(
                fileName = safeName,
                targetPath = newFile.absolutePath,
            )
        }
        return renamed
    }

    suspend fun deleteDownloads(ids: Set<String>, deleteFiles: Boolean) {
        ensureInitialized()
        if (ids.isEmpty()) return
        for (id in ids) {
            activeJobs.remove(id)?.cancel()
            requestHeadersById.remove(id)
            notificationHelper.cancelItemNotification(id)
        }
        val toRemove = _items.value.filter { it.id in ids }
        for (item in toRemove) {
            progressStore.clear(item.targetPath)
            if (deleteFiles) {
                val file = File(item.targetPath)
                if (file.exists()) {
                    file.delete()
                }
            }
        }
        stateMutex.withLock {
            val remaining = _items.value.filterNot { it.id in ids }
            _items.value = remaining
            queueStore.saveItems(remaining)
        }
        _segmentSnapshots.value = _segmentSnapshots.value - ids
        _speedById.value = _speedById.value - ids
        _avgSpeedById.value = _avgSpeedById.value - ids
        ids.forEach { retryCountById.remove(it) }
        notifyIfIdle()
    }

    suspend fun processQueueFromWorker() {
        ensureInitialized()
        evaluateQueue(triggerExecution = false, fromBackground = false)
    }

    suspend fun stopAllActiveForSystemConstraint() {
        ensureInitialized()
        val runningIds = activeJobs.keys.toList()
        for (id in runningIds) {
            val job = activeJobs.remove(id)
            updateItem(id) { item ->
                if (item.status == DownloadStatus.RUNNING) {
                    item.copy(status = DownloadStatus.WAITING_NETWORK)
                } else {
                    item
                }
            }?.let { notificationHelper.notifyItem(it) }
            job?.cancel()
        }
    }

    suspend fun recoverPendingDownloads(fromBackground: Boolean) {
        ensureInitialized()
        val snapshot = _items.value
        val currentSettings = _settings.value
        val now = System.currentTimeMillis()

        val nextScheduled = DownloadQueuePlanner.nextScheduledEpochMs(snapshot, now)
        if (nextScheduled != null) {
            DownloadScheduler.scheduleDeferredRun(appContext, nextScheduled, currentSettings)
        }

        val hasImmediatePending = snapshot.any { item ->
            item.status == DownloadStatus.QUEUED ||
                item.status == DownloadStatus.WAITING_NETWORK ||
                item.status == DownloadStatus.RUNNING ||
                (item.status == DownloadStatus.SCHEDULED && (item.scheduledAtEpochMs ?: 0L) <= now)
        }

        if (hasImmediatePending) {
            val estimated = snapshot
                .filter { it.isPendingRecovery && it.totalBytes > 0L }
                .sumOf { (it.totalBytes - it.downloadedBytes).coerceAtLeast(0L) }
                .takeIf { it > 0L }
            DownloadScheduler.startDownloads(
                context = appContext,
                settings = currentSettings,
                estimatedDownloadBytes = estimated,
                fromBackground = fromBackground,
            )
        }
    }

    fun hasActiveDownloads(): Boolean = activeJobs.isNotEmpty()

    private suspend fun handleConnectivityPolicyChange() {
        val currentSettings = _settings.value
        val online = isNetworkAvailable()
        val unmeteredWifi = isUnmeteredWifi()
        if (!online || (currentSettings.wifiOnly && !unmeteredWifi)) {
            stopAllActiveForSystemConstraint()
        } else {
            evaluateQueue(triggerExecution = true, fromBackground = true)
        }
    }

    private suspend fun evaluateQueue(triggerExecution: Boolean, fromBackground: Boolean) {
        val currentSettings = _settings.value
        val now = System.currentTimeMillis()
        val online = isNetworkAvailable()
        val unmeteredWifi = isUnmeteredWifi()

        val nextScheduled = DownloadQueuePlanner.nextScheduledEpochMs(_items.value, now)
        if (nextScheduled != null) {
            DownloadScheduler.scheduleDeferredRun(appContext, nextScheduled, currentSettings)
        }

        val toStart = DownloadQueuePlanner.selectNextToStart(
            items = _items.value,
            settings = currentSettings,
            isNetworkAvailable = online,
            isUnmeteredWifi = unmeteredWifi,
            nowEpochMs = now,
        )

        if (toStart.isEmpty()) {
            notifyIfIdle()
            return
        }

        if (triggerExecution) {
            DownloadScheduler.startDownloads(
                context = appContext,
                settings = currentSettings,
                fromBackground = fromBackground,
            )
            return
        }

        for (item in toStart) {
            launchDownload(item)
        }
    }

    private suspend fun launchDownload(item: QueuedDownload) {
        if (activeJobs.containsKey(item.id)) return

        val started = updateItem(item.id) { current ->
            current.copy(status = DownloadStatus.RUNNING, errorMessage = null)
        } ?: return
        // Avoid showing a duplicate "Preparing download queue…" notification alongside the active item.
        notificationHelper.cancelSummaryNotification()
        notificationHelper.notifyItem(started)

        lateinit var launchedJob: Job
        launchedJob = scope.launch {
            var lastNotifyMs = 0L
            val sessionStartMs = System.currentTimeMillis()
            val sessionStartBytes = started.downloadedBytes
            var lastBytesSample = started.downloadedBytes
            var lastSpeedSampleMs = sessionStartMs
            var resetRetryOnProgressDone = false
            try {
                val headers = requestHeadersById[started.id].orEmpty()
                val isHls = started.url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
                val finalBytes: Long = if (isHls) {
                    val hlsWorkDir = File(appContext.filesDir, "hls_${started.id}")
                    val hlsResult = hlsDownloader.download(
                        playlistUrl = started.url,
                        outputFile = File(started.targetPath),
                        workDir = hlsWorkDir,
                        connections = started.connections,
                        headers = headers,
                        onProgress = { progress ->
                            if (activeJobs[started.id] !== launchedJob) return@download
                            if (!resetRetryOnProgressDone && progress.downloadedBytes - sessionStartBytes >= RETRY_RESET_PROGRESS_BYTES) {
                                retryCountById[started.id] = 0
                                resetRetryOnProgressDone = true
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 750L) {
                                val elapsedMs = (now - lastSpeedSampleMs).coerceAtLeast(1L)
                                val deltaBytes = (progress.downloadedBytes - lastBytesSample).coerceAtLeast(0L)
                                val speedBps = (deltaBytes * 1000L) / elapsedMs
                                val sessionElapsedMs = (now - sessionStartMs).coerceAtLeast(1L)
                                val avgSpeedBps = ((progress.downloadedBytes - sessionStartBytes).coerceAtLeast(0L) * 1000L) / sessionElapsedMs
                                lastBytesSample = progress.downloadedBytes
                                lastSpeedSampleMs = now
                                lastNotifyMs = now
                                _speedById.value = _speedById.value + (started.id to speedBps)
                                _avgSpeedById.value = _avgSpeedById.value + (started.id to avgSpeedBps)
                                scope.launch {
                                    if (activeJobs[started.id] !== launchedJob) return@launch
                                    val updated = updateItem(started.id) { current ->
                                        if (current.status == DownloadStatus.RUNNING) {
                                            current.copy(downloadedBytes = progress.downloadedBytes)
                                        } else {
                                            current
                                        }
                                    }
                                    if (updated != null &&
                                        updated.status == DownloadStatus.RUNNING &&
                                        activeJobs[started.id] === launchedJob
                                    ) {
                                        notificationHelper.notifyItem(updated)
                                    }
                                }
                            }
                        },
                    )
                    hlsResult.totalBytes
                } else {
                    val result = downloader.download(
                        request = DownloadRequest(
                            url = started.url,
                            targetFile = File(started.targetPath),
                            connections = started.connections,
                            headers = headers,
                            bandwidthLimiter = bandwidthLimiter,
                        ),
                        progressStore = progressStore,
                        progressKey = started.targetPath,
                        onProgress = { progress ->
                            if (activeJobs[started.id] !== launchedJob) return@download
                            if (!resetRetryOnProgressDone && progress.downloadedBytes - sessionStartBytes >= RETRY_RESET_PROGRESS_BYTES) {
                                retryCountById[started.id] = 0
                                resetRetryOnProgressDone = true
                            }
                            val now = System.currentTimeMillis()
                            if (now - lastNotifyMs >= 750L) {
                                val elapsedMs = (now - lastSpeedSampleMs).coerceAtLeast(1L)
                                val deltaBytes = (progress.downloadedBytes - lastBytesSample).coerceAtLeast(0L)
                                val speedBps = (deltaBytes * 1000L) / elapsedMs
                                val sessionElapsedMs = (now - sessionStartMs).coerceAtLeast(1L)
                                val avgSpeedBps = ((progress.downloadedBytes - sessionStartBytes).coerceAtLeast(0L) * 1000L) / sessionElapsedMs
                                lastBytesSample = progress.downloadedBytes
                                lastSpeedSampleMs = now
                                lastNotifyMs = now
                                _segmentSnapshots.value = _segmentSnapshots.value + (started.id to progress.segments)
                                _speedById.value = _speedById.value + (started.id to speedBps)
                                _avgSpeedById.value = _avgSpeedById.value + (started.id to avgSpeedBps)
                                scope.launch {
                                    if (activeJobs[started.id] !== launchedJob) return@launch
                                    val updated = updateItem(started.id) { current ->
                                        if (current.status == DownloadStatus.RUNNING) {
                                            current.copy(
                                                downloadedBytes = progress.downloadedBytes,
                                                totalBytes = progress.totalBytes ?: current.totalBytes,
                                            )
                                        } else {
                                            current
                                        }
                                    }
                                    if (updated != null &&
                                        updated.status == DownloadStatus.RUNNING &&
                                        activeJobs[started.id] === launchedJob
                                    ) {
                                        notificationHelper.notifyItem(updated)
                                    }
                                }
                            }
                        },
                    )
                    result.totalBytes
                }

                // Remove active job BEFORE posting COMPLETED notification so no stale progress update overwrites it.
                activeJobs.remove(started.id, launchedJob)
                retryCountById.remove(started.id)
                val completed = updateItem(started.id) { current ->
                    current.copy(
                        status = DownloadStatus.COMPLETED,
                        downloadedBytes = finalBytes,
                        totalBytes = finalBytes,
                        errorMessage = null,
                    )
                }
                requestHeadersById.remove(started.id)
                _speedById.value = _speedById.value - started.id
                copyCompletedFileToPreferredFolder(File(started.targetPath), started.fileName)
                if (completed != null) {
                    notificationHelper.notifyItem(completed)
                }
            } catch (_: CancellationException) {
                // Status was already transitioned to PAUSED, CANCELLED, or WAITING_NETWORK by caller.
            } catch (e: Exception) {
                activeJobs.remove(started.id, launchedJob)
                val attemptsDone = retryCountById[started.id] ?: 0
                if (attemptsDone < maxAutoRetries) {
                    val nextAttempt = attemptsDone + 1
                    retryCountById[started.id] = nextAttempt
                    updateItem(started.id) { current ->
                        current.copy(
                            status = DownloadStatus.QUEUED,
                            errorMessage = null,
                        )
                    }
                    Log.i(TAG, "Auto-retrying download id=${started.id} (attempt $nextAttempt/$maxAutoRetries)")
                    delay(1_500L * nextAttempt)
                } else {
                    requestHeadersById.remove(started.id)
                    retryCountById.remove(started.id)
                    val failed = updateItem(started.id) { current ->
                        current.copy(
                            status = DownloadStatus.FAILED,
                            errorMessage = e.message ?: appContext.getString(R.string.download_error_generic),
                        )
                    }
                    if (failed != null) {
                        notificationHelper.notifyItem(failed)
                    }
                    Log.w(TAG, "Download failed for id=${started.id}: ${e.javaClass.simpleName}")
                }
            } finally {
                activeJobs.remove(started.id, launchedJob)
                _speedById.value = _speedById.value - started.id
                evaluateQueue(triggerExecution = false, fromBackground = false)
            }
        }

        activeJobs[item.id] = launchedJob
    }

    private suspend fun updateItem(
        id: String,
        transform: (QueuedDownload) -> QueuedDownload,
    ): QueuedDownload? = stateMutex.withLock {
        var result: QueuedDownload? = null
        val updated = _items.value.map { current ->
            if (current.id == id) {
                transform(current).also { result = it }
            } else {
                current
            }
        }
        _items.value = updated
        queueStore.saveItems(updated)
        result
    }

    private fun notifyIfIdle() {
        if (activeJobs.isEmpty()) {
            notificationHelper.cancelSummaryNotification()
            onIdleCallback?.invoke()
        }
    }

    private fun copyCompletedFileToPreferredFolder(sourceFile: File, fileName: String) {
        val treeUriStr = preferredFolderUri
        if (treeUriStr.isBlank() || !sourceFile.exists()) return
        if (!treeUriStr.startsWith("content://")) return

        try {
            val treeUri = Uri.parse(treeUriStr)
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val baseDocId = if (rootDocId.equals("primary:Download", ignoreCase = true) ||
                rootDocId.equals("primary:", ignoreCase = true)
            ) {
                val ziplaneUri = findOrCreateSubfolder(treeUri, rootDocId, "Ziplane")
                if (ziplaneUri != null) DocumentsContract.getDocumentId(ziplaneUri) else rootDocId
            } else {
                rootDocId
            }
            val categoryFolderName = CategoryFolderResolver.folderNameFor(fileName)
            val targetParentUri = findOrCreateSubfolder(treeUri, baseDocId, categoryFolderName)
                ?: DocumentsContract.buildDocumentUriUsingTree(treeUri, baseDocId)

            val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val createdUri = DocumentsContract.createDocument(
                appContext.contentResolver,
                targetParentUri,
                mime,
                fileName,
            ) ?: return

            appContext.contentResolver.openOutputStream(createdUri)?.use { out ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(out)
                }
                out.flush()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to export completed file to selected folder: ${e.javaClass.simpleName}")
        }
    }

    private fun findOrCreateSubfolder(
        treeUri: Uri,
        parentDocId: String,
        folderName: String,
    ): Uri? {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        appContext.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                if (name.equals(folderName, ignoreCase = true) &&
                    mime == DocumentsContract.Document.MIME_TYPE_DIR &&
                    idIdx >= 0
                ) {
                    val docId = cursor.getString(idIdx)
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                }
            }
        }

        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        return DocumentsContract.createDocument(
            appContext.contentResolver,
            parentDocUri,
            DocumentsContract.Document.MIME_TYPE_DIR,
            folderName,
        )
    }

    private fun isNetworkAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isUnmeteredWifi(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    companion object {
        private const val TAG = "DownloadCoordinator"
        private const val RETRY_RESET_PROGRESS_BYTES = 64L * 1024L

        @Volatile
        private var instance: DownloadCoordinator? = null

        fun getInstance(context: Context): DownloadCoordinator {
            return instance ?: synchronized(this) {
                instance ?: DownloadCoordinator(context.applicationContext).also { instance = it }
            }
        }
    }
}

