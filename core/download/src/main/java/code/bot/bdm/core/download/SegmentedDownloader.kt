package code.bot.bdm.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean

class SegmentedDownloader(
    private val client: OkHttpClient,
) {
    constructor() : this(OkHttpClient())

    suspend fun download(
        request: DownloadRequest,
        progressStore: SegmentProgressStore? = null,
        progressKey: String = request.targetFile.absolutePath,
        onProgress: ((DownloadProgressState) -> Unit)? = null,
    ): DownloadResult = withContext(Dispatchers.IO) {
        ensureParentDirectory(request.targetFile)

        val metadata = probeServer(request)
        val totalBytes = metadata.totalBytes
        val canSegment = metadata.acceptRanges && totalBytes != null && totalBytes > 0L

        if (!canSegment || request.connections == 1) {
            return@withContext downloadSingleConnection(
                request = request,
                knownTotalBytes = totalBytes,
                onProgress = onProgress,
            )
        }

        val initialSegments = resolveInitialSegments(
            request = request,
            metadata = metadata,
            totalBytes = totalBytes,
            progressStore = progressStore,
            progressKey = progressKey,
        )

        val coordinator = SegmentCoordinator(
            initialSegments = initialSegments,
            minSplitBytes = request.minSplitBytes,
        )

        try {
            downloadSegmented(
                request = request,
                metadata = metadata,
                totalBytes = totalBytes,
                coordinator = coordinator,
                progressStore = progressStore,
                progressKey = progressKey,
                onProgress = onProgress,
            )
        } catch (_: RangeNotSupportedException) {
            progressStore?.clear(progressKey)
            return@withContext downloadSingleConnection(
                request = request,
                knownTotalBytes = totalBytes,
                onProgress = onProgress,
            )
        } catch (e: SegmentAccessDeniedException) {

            if (coordinator.totalDownloaded() == 0L) {
                progressStore?.clear(progressKey)
                return@withContext downloadSingleConnection(
                    request = request,
                    knownTotalBytes = totalBytes,
                    onProgress = onProgress,
                )
            }
            saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)
            throw e
        }
    }

    internal suspend fun probeServer(request: DownloadRequest): DownloadMetadata =
        withContext(Dispatchers.IO) {
            var headMeta = DownloadMetadata(
                totalBytes = null,
                acceptRanges = false,
                etag = null,
                lastModified = null,
            )

            val headRequest = buildRequest(request)
                .head()
                .build()

            try {
                client.newCall(headRequest).execute().use { response ->
                    if (response.isSuccessful) {
                        val totalBytes = parseContentLength(response)
                        val acceptRanges = response.header("Accept-Ranges")
                            ?.equals("bytes", ignoreCase = true) == true
                        headMeta = DownloadMetadata(
                            totalBytes = totalBytes,
                            acceptRanges = acceptRanges,
                            etag = response.header("ETag"),
                            lastModified = response.header("Last-Modified"),
                        )
                        if (acceptRanges && totalBytes != null && totalBytes > 0L) {
                            return@withContext headMeta
                        }
                    }
                }
            } catch (e: IOException) {

            }


            val rangeProbeRequest = buildRequest(request)
                .header("Range", "bytes=0-0")
                .get()
                .build()

            try {
                client.newCall(rangeProbeRequest).execute().use { response ->
                    if (response.code == 206) {
                        val totalFromRange = response.header("Content-Range")
                            ?.substringAfter('/', missingDelimiterValue = "")
                            ?.trim()
                            ?.toLongOrNull()
                            ?.takeIf { it > 0L }
                            ?: headMeta.totalBytes
                        return@withContext DownloadMetadata(
                            totalBytes = totalFromRange,
                            acceptRanges = totalFromRange != null && totalFromRange > 0L,
                            etag = response.header("ETag") ?: headMeta.etag,
                            lastModified = response.header("Last-Modified") ?: headMeta.lastModified,
                        )
                    }
                    if (response.isSuccessful) {
                        val totalBytes = parseContentLength(response) ?: headMeta.totalBytes
                        return@withContext DownloadMetadata(
                            totalBytes = totalBytes,
                            acceptRanges = false,
                            etag = response.header("ETag") ?: headMeta.etag,
                            lastModified = response.header("Last-Modified") ?: headMeta.lastModified,
                        )
                    }
                }
            } catch (e: IOException) {
                if (headMeta.totalBytes == null) {
                    throw DownloadException("Failed to probe download resource", e)
                }
            }

            headMeta
        }

    private suspend fun resolveInitialSegments(
        request: DownloadRequest,
        metadata: DownloadMetadata,
        totalBytes: Long,
        progressStore: SegmentProgressStore?,
        progressKey: String,
    ): List<SegmentState> {
        val saved = progressStore?.load(progressKey)
        if (saved != null && isResumeCompatible(saved, metadata, totalBytes) && request.targetFile.exists()) {
            return saved.segments
        }

        if (saved != null) {
            progressStore.clear(progressKey)
        }
        return SegmentCoordinator.partition(totalBytes, request.connections)
    }

    private fun isResumeCompatible(
        saved: SavedDownloadState,
        metadata: DownloadMetadata,
        totalBytes: Long,
    ): Boolean {
        if (saved.totalBytes != totalBytes) return false
        if (saved.etag != null && metadata.etag != null && saved.etag != metadata.etag) return false
        if (saved.lastModified != null && metadata.lastModified != null &&
            saved.lastModified != metadata.lastModified
        ) {
            return false
        }
        return SegmentCoordinator.isValidCoverage(saved.segments, totalBytes)
    }

    private suspend fun downloadSegmented(
        request: DownloadRequest,
        metadata: DownloadMetadata,
        totalBytes: Long,
        coordinator: SegmentCoordinator,
        progressStore: SegmentProgressStore?,
        progressKey: String,
        onProgress: ((DownloadProgressState) -> Unit)?,
    ): DownloadResult {
        val activeWorkers = AtomicInteger(0)
        val lastSaveAtMs = AtomicLong(0L)
        val maxAllowedWorkers = AtomicInteger(minOf(request.connections.toLong(), totalBytes).toInt())
        val rateLimitedOnce = AtomicBoolean(false)

        RandomAccessFile(request.targetFile, "rw").use { raf ->
            if (raf.length() != totalBytes) {
                raf.setLength(totalBytes)
            }
            val channel = raf.channel
            saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)

            try {
                coroutineScope {
                    val workerCount = maxAllowedWorkers.get()
                    repeat(workerCount) { workerIdx ->
                        launch(Dispatchers.IO) {
                            activeWorkers.incrementAndGet()
                            try {
                                runWorker(
                                    workerIndex = workerIdx,
                                    request = request,
                                    metadata = metadata,
                                    totalBytes = totalBytes,
                                    channel = channel,
                                    coordinator = coordinator,
                                    progressStore = progressStore,
                                    progressKey = progressKey,
                                    activeWorkers = activeWorkers,
                                    maxAllowedWorkers = maxAllowedWorkers,
                                    rateLimitedOnce = rateLimitedOnce,
                                    lastSaveAtMs = lastSaveAtMs,
                                    onProgress = onProgress,
                                )
                            } finally {
                                activeWorkers.decrementAndGet()
                            }
                        }
                    }
                }
            } catch (e: Throwable) {
                saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)
                throw e
            }

            channel.force(true)
        }

        if (!coordinator.allComplete()) {
            saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)
            throw DownloadException(
                "Incomplete segmented download: ${coordinator.totalDownloaded()} of $totalBytes bytes written"
            )
        }

        val finalLength = request.targetFile.length()
        if (finalLength != totalBytes) {
            throw DownloadException(
                "File size mismatch after download: expected $totalBytes bytes, got $finalLength bytes"
            )
        }

        progressStore?.clear(progressKey)
        onProgress?.invoke(
            DownloadProgressState(
                downloadedBytes = totalBytes,
                totalBytes = totalBytes,
                activeConnections = 0,
                splitCount = coordinator.splitCount(),
                segments = coordinator.snapshot(),
                usedSegmentedMode = true,
            )
        )

        return DownloadResult(
            file = request.targetFile,
            totalBytes = totalBytes,
            segmentsUsed = coordinator.segmentCount(),
            splitCount = coordinator.splitCount(),
            usedSegmentedMode = true,
        )
    }

    private suspend fun runWorker(
        workerIndex: Int,
        request: DownloadRequest,
        metadata: DownloadMetadata,
        totalBytes: Long,
        channel: FileChannel,
        coordinator: SegmentCoordinator,
        progressStore: SegmentProgressStore?,
        progressKey: String,
        activeWorkers: AtomicInteger,
        maxAllowedWorkers: AtomicInteger,
        rateLimitedOnce: AtomicBoolean,
        lastSaveAtMs: AtomicLong,
        onProgress: ((DownloadProgressState) -> Unit)?,
    ) {
        val buffer = ByteArray(request.bufferSizeBytes)

        while (workerIndex < maxAllowedWorkers.get()) {
            val lease = coordinator.acquireNextWork() ?: break
            var keepRunning = true
            try {
                downloadLease(
                    request = request,
                    metadata = metadata,
                    totalBytes = totalBytes,
                    lease = lease,
                    buffer = buffer,
                    channel = channel,
                    coordinator = coordinator,
                    progressStore = progressStore,
                    progressKey = progressKey,
                    activeWorkers = activeWorkers,
                    lastSaveAtMs = lastSaveAtMs,
                    onProgress = onProgress,
                )
            } catch (e: SegmentAccessDeniedException) {
                val currentLimit = maxAllowedWorkers.get()
                if (coordinator.totalDownloaded() == 0L && currentLimit <= 1) {
                    throw e
                }
                if (currentLimit > 1) {
                    val halved = maxOf(1, currentLimit / 2)
                    maxAllowedWorkers.compareAndSet(currentLimit, halved)
                    rateLimitedOnce.set(true)
                    keepRunning = workerIndex < halved
                    if (!keepRunning) {
                        return
                    }
                    delay(1_000L)
                } else {
                    throw e
                }
            } finally {
                coordinator.release(lease.index)
                saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)
            }
            if (!keepRunning) break
        }
    }

    private suspend fun downloadLease(
        request: DownloadRequest,
        metadata: DownloadMetadata,
        totalBytes: Long,
        lease: SegmentCoordinator.SegmentLease,
        buffer: ByteArray,
        channel: FileChannel,
        coordinator: SegmentCoordinator,
        progressStore: SegmentProgressStore?,
        progressKey: String,
        activeWorkers: AtomicInteger,
        lastSaveAtMs: AtomicLong,
        onProgress: ((DownloadProgressState) -> Unit)?,
    ) {
        val rangeHeader = "bytes=${lease.startOffset}-${lease.initialEndOffset}"
        val retryDelaysMs = longArrayOf(500L, 1_500L, 3_000L)
        var attempt = 0

        while (true) {
            currentCoroutineContext().ensureActive()
            val segmentRequest = buildRequest(request)
                .header("Range", rangeHeader)
                .get()
                .build()

            val call = client.newCall(segmentRequest)
            val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }

            var shouldRetry = false
            var retryDelayMs = 0L

            try {
                call.execute().use { response ->
                    when (response.code) {
                        206 -> {
                            val body = response.body
                                ?: throw DownloadException("Empty response body for segment ${lease.index}")
                            val stream = body.byteStream()

                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val endOffset = coordinator.currentEnd(lease.index)
                                if (endOffset < lease.startOffset) break

                                val bytesRead = stream.read(buffer)
                                if (bytesRead == -1) break

                                val slice = coordinator.claimWriteRange(lease.index, bytesRead)
                                if (slice.length == 0) {
                                    break
                                }

                                writeFullyAtOffset(channel, buffer, slice.length, slice.offset)
                                coordinator.commitWrite(lease.index, slice.length)
                                request.bandwidthLimiter?.acquire(slice.length)

                                maybeSaveAndEmitProgress(
                                    metadata = metadata,
                                    totalBytes = totalBytes,
                                    coordinator = coordinator,
                                    progressStore = progressStore,
                                    progressKey = progressKey,
                                    activeWorkers = activeWorkers,
                                    lastSaveAtMs = lastSaveAtMs,
                                    saveIntervalMs = request.progressSaveIntervalMs,
                                    onProgress = onProgress,
                                )

                                if (slice.length < bytesRead) {
                                    break
                                }
                            }
                            return
                        }
                        200 -> throw RangeNotSupportedException("Server ignored Range header and returned 200 OK")
                        403, 429, 500, 502, 503, 504 -> {
                            if (attempt < retryDelaysMs.size) {
                                shouldRetry = true
                                retryDelayMs = retryDelaysMs[attempt]
                                attempt++
                            } else if (response.code == 403 || response.code == 429) {
                                throw SegmentAccessDeniedException(
                                    "HTTP ${response.code} persisted for segment ${lease.index} after $attempt retries"
                                )
                            } else {
                                throw DownloadException(
                                    "Unexpected HTTP status ${response.code} for segment ${lease.index}"
                                )
                            }
                        }
                        else -> throw DownloadException(
                            "Unexpected HTTP status ${response.code} for segment ${lease.index}"
                        )
                    }
                }
            } finally {
                cancelHandle.dispose()
            }

            if (shouldRetry) {
                delay(retryDelayMs)
            }
        }
    }

    private suspend fun downloadSingleConnection(
        request: DownloadRequest,
        knownTotalBytes: Long?,
        onProgress: ((DownloadProgressState) -> Unit)?,
    ): DownloadResult {
        val getRequest = buildRequest(request)
            .get()
            .build()

        val call = client.newCall(getRequest)
        val cancelHandle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }

        try {
            call.execute().use { response ->
                if (!response.isSuccessful) {
                    throw DownloadException("Unexpected HTTP status ${response.code}")
                }
                val body = response.body ?: throw DownloadException("Empty response body")
                val totalBytes = parseContentLength(response) ?: knownTotalBytes
                val buffer = ByteArray(request.bufferSizeBytes)
                var downloaded = 0L

                FileOutputStream(request.targetFile, false).use { output ->
                    val input = body.byteStream()
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        request.bandwidthLimiter?.acquire(read)
                        onProgress?.invoke(
                            DownloadProgressState(
                                downloadedBytes = downloaded,
                                totalBytes = totalBytes,
                                activeConnections = 1,
                                splitCount = 0,
                                segments = listOf(
                                    SegmentState(
                                        index = 0,
                                        start = 0L,
                                        end = maxOf(0L, (totalBytes ?: downloaded) - 1L),
                                        downloaded = downloaded,
                                    )
                                ),
                                usedSegmentedMode = false,
                            )
                        )
                    }
                    output.flush()
                }

                if (totalBytes != null && totalBytes >= 0L && downloaded != totalBytes) {
                    throw DownloadException(
                        "Incomplete single connection download: expected $totalBytes bytes, got $downloaded bytes"
                    )
                }

                return DownloadResult(
                    file = request.targetFile,
                    totalBytes = downloaded,
                    segmentsUsed = 1,
                    splitCount = 0,
                    usedSegmentedMode = false,
                )
            }
        } finally {
            cancelHandle.dispose()
        }
    }

    private suspend fun maybeSaveAndEmitProgress(
        metadata: DownloadMetadata,
        totalBytes: Long,
        coordinator: SegmentCoordinator,
        progressStore: SegmentProgressStore?,
        progressKey: String,
        activeWorkers: AtomicInteger,
        lastSaveAtMs: AtomicLong,
        saveIntervalMs: Long,
        onProgress: ((DownloadProgressState) -> Unit)?,
    ) {
        val now = System.currentTimeMillis()
        val prev = lastSaveAtMs.get()
        if (now - prev >= saveIntervalMs && lastSaveAtMs.compareAndSet(prev, now)) {
            saveProgress(progressStore, progressKey, metadata, totalBytes, coordinator)
        }
        onProgress?.invoke(
            DownloadProgressState(
                downloadedBytes = coordinator.totalDownloaded(),
                totalBytes = totalBytes,
                activeConnections = activeWorkers.get(),
                splitCount = coordinator.splitCount(),
                segments = coordinator.snapshot(),
                usedSegmentedMode = true,
            )
        )
    }

    private suspend fun saveProgress(
        progressStore: SegmentProgressStore?,
        progressKey: String,
        metadata: DownloadMetadata,
        totalBytes: Long,
        coordinator: SegmentCoordinator,
    ) {
        if (progressStore == null) return
        progressStore.save(
            progressKey,
            SavedDownloadState(
                totalBytes = totalBytes,
                etag = metadata.etag,
                lastModified = metadata.lastModified,
                segments = coordinator.snapshot(),
            ),
        )
    }

    private fun writeFullyAtOffset(
        channel: FileChannel,
        buffer: ByteArray,
        length: Int,
        offset: Long,
    ) {
        val byteBuffer = ByteBuffer.wrap(buffer, 0, length)
        var position = offset
        while (byteBuffer.hasRemaining()) {
            val written = channel.write(byteBuffer, position)
            if (written <= 0) {
                throw IOException("Failed to write bytes at offset $position")
            }
            position += written
        }
    }

    private fun buildRequest(request: DownloadRequest): Request.Builder {
        val builder = Request.Builder().url(request.url)
        var hasAccept = false
        for ((name, value) in request.headers) {
            if (name.equals("Accept", ignoreCase = true)) hasAccept = true
            builder.header(name, value)
        }
        if (!hasAccept) {
            builder.header("Accept", "*/*")
        }
        return builder
    }

    private fun parseContentLength(response: Response): Long? {
        val header = response.header("Content-Length") ?: return null
        val value = header.toLongOrNull() ?: return null
        return value.takeIf { it > 0L }
    }

    private fun ensureParentDirectory(file: File) {
        val parent = file.parentFile ?: return
        if (!parent.exists() && !parent.mkdirs()) {
            throw DownloadException("Failed to create target directory: ${parent.name}")
        }
    }
}

