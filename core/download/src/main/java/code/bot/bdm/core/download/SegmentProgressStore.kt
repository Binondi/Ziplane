package code.bot.bdm.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

data class SavedDownloadState(
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val segments: List<SegmentState>,
)

interface SegmentProgressStore {
    suspend fun load(key: String): SavedDownloadState?
    suspend fun save(key: String, state: SavedDownloadState)
    suspend fun clear(key: String)
}

class FileSegmentProgressStore(
    private val directory: File,
) : SegmentProgressStore {

    private val mutex = Mutex()

    override suspend fun load(key: String): SavedDownloadState? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = stateFileFor(key)
            if (!file.exists()) return@withLock null
            val lines = file.readLines(Charsets.UTF_8)
            parseState(lines)
        }
    }

    override suspend fun save(key: String, state: SavedDownloadState): Unit = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Failed to create progress store directory: ${directory.name}")
            }
            val target = stateFileFor(key)
            val temp = File(directory, "${target.name}.tmp")
            temp.writeText(formatState(state), Charsets.UTF_8)
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        }
    }

    override suspend fun clear(key: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val file = stateFileFor(key)
            if (file.exists()) {
                file.delete()
            }
            val temp = File(directory, "${file.name}.tmp")
            if (temp.exists()) {
                temp.delete()
            }
        }
    }

    private fun stateFileFor(key: String): File {
        val safeKey = key.hashCode().toUInt().toString(16).padStart(8, '0')
        val namePart = FileNameSanitizer.sanitize(key.substringAfterLast('/').substringAfterLast('\\'))
            .take(48)
        return File(directory, "${namePart}_${safeKey}.bdmseg")
    }

    private fun formatState(state: SavedDownloadState): String {
        val sb = StringBuilder()
        sb.appendLine("totalBytes=${state.totalBytes}")
        sb.appendLine("etag=${state.etag.orEmpty()}")
        sb.appendLine("lastModified=${state.lastModified.orEmpty()}")
        for (segment in state.segments) {
            sb.appendLine("seg=${segment.index},${segment.start},${segment.end},${segment.downloaded}")
        }
        return sb.toString()
    }

    private fun parseState(lines: List<String>): SavedDownloadState? {
        var totalBytes: Long? = null
        var etag: String? = null
        var lastModified: String? = null
        val segments = mutableListOf<SegmentState>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("totalBytes=") -> {
                    totalBytes = line.removePrefix("totalBytes=").toLongOrNull() ?: return null
                }
                line.startsWith("etag=") -> {
                    etag = line.removePrefix("etag=").ifEmpty { null }
                }
                line.startsWith("lastModified=") -> {
                    lastModified = line.removePrefix("lastModified=").ifEmpty { null }
                }
                line.startsWith("seg=") -> {
                    val parts = line.removePrefix("seg=").split(',')
                    if (parts.size != 4) return null
                    val index = parts[0].toIntOrNull() ?: return null
                    val start = parts[1].toLongOrNull() ?: return null
                    val end = parts[2].toLongOrNull() ?: return null
                    val downloaded = parts[3].toLongOrNull() ?: return null
                    if (index < 0 || start < 0L || end < start || downloaded !in 0L..(end - start + 1L)) {
                        return null
                    }
                    segments.add(SegmentState(index, start, end, downloaded))
                }
            }
        }

        val resolvedTotal = totalBytes ?: return null
        if (resolvedTotal <= 0L || segments.isEmpty()) return null
        return SavedDownloadState(
            totalBytes = resolvedTotal,
            etag = etag,
            lastModified = lastModified,
            segments = segments,
        )
    }
}

