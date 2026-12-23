package code.bot.bdm.core.download
internal class SegmentCoordinator(
    initialSegments: List<SegmentState>,
    private val minSplitBytes: Long,
) {
    internal data class SegmentLease(
        val index: Int,
        val startOffset: Long,
        val initialEndOffset: Long,
    )

    internal data class WriteSlice(
        val offset: Long,
        val length: Int,
    )

    private class MutableSegment(
        val index: Int,
        val start: Long,
        var end: Long,
        var downloaded: Long,
        var claimed: Long = downloaded,
        var assigned: Boolean = false,
    ) {
        val length: Long get() = end - start + 1L
        val uncommittedRemaining: Long get() = length - claimed
        val isComplete: Boolean get() = downloaded >= length
        val isClaimedComplete: Boolean get() = claimed >= length

        fun toState(): SegmentState = SegmentState(
            index = index,
            start = start,
            end = end,
            downloaded = downloaded.coerceIn(0L, length),
        )
    }

    private val lock = Any()
    private val segments: MutableList<MutableSegment> = initialSegments
        .sortedBy { it.start }
        .map {
            MutableSegment(
                index = it.index,
                start = it.start,
                end = it.end,
                downloaded = it.downloaded,
                claimed = it.downloaded,
                assigned = false,
            )
        }
        .toMutableList()
    private var nextIndex: Int = (segments.maxOfOrNull { it.index } ?: -1) + 1
    private var splitCount: Int = 0

    fun acquireNextWork(): SegmentLease? = synchronized(lock) {
        val unassigned = segments
            .filter { !it.assigned && !it.isClaimedComplete }
            .maxByOrNull { it.uncommittedRemaining }

        if (unassigned != null) {
            unassigned.assigned = true
            return@synchronized SegmentLease(
                index = unassigned.index,
                startOffset = unassigned.start + unassigned.claimed,
                initialEndOffset = unassigned.end,
            )
        }

        val largest = segments
            .filter { it.uncommittedRemaining >= minSplitBytes }
            .maxByOrNull { it.uncommittedRemaining }
            ?: return@synchronized null

        val remaining = largest.uncommittedRemaining
        val currentOffset = largest.start + largest.claimed
        val splitPoint = currentOffset + (remaining / 2L)
        if (splitPoint <= currentOffset || splitPoint > largest.end) {
            return@synchronized null
        }

        val oldEnd = largest.end
        largest.end = splitPoint - 1L

        val newSegment = MutableSegment(
            index = nextIndex++,
            start = splitPoint,
            end = oldEnd,
            downloaded = 0L,
            claimed = 0L,
            assigned = true,
        )
        segments.add(newSegment)
        splitCount++

        SegmentLease(
            index = newSegment.index,
            startOffset = newSegment.start,
            initialEndOffset = newSegment.end,
        )
    }

    fun claimWriteRange(segmentIndex: Int, requestedBytes: Int): WriteSlice = synchronized(lock) {
        val segment = segments.firstOrNull { it.index == segmentIndex }
            ?: return@synchronized WriteSlice(0L, 0)

        val offset = segment.start + segment.claimed
        val remaining = segment.end - offset + 1L
        if (remaining <= 0L || requestedBytes <= 0) {
            return@synchronized WriteSlice(offset, 0)
        }

        val allowed = minOf(requestedBytes.toLong(), remaining).toInt()
        segment.claimed += allowed
        WriteSlice(offset = offset, length = allowed)
    }

    fun commitWrite(segmentIndex: Int, bytesWritten: Int) = synchronized(lock) {
        val segment = segments.firstOrNull { it.index == segmentIndex } ?: return@synchronized
        val newDownloaded = (segment.downloaded + bytesWritten).coerceAtMost(segment.claimed)
        segment.downloaded = newDownloaded
    }

    fun release(segmentIndex: Int) = synchronized(lock) {
        val segment = segments.firstOrNull { it.index == segmentIndex } ?: return@synchronized
        segment.claimed = segment.downloaded
        segment.assigned = false
    }

    fun currentEnd(segmentIndex: Int): Long = synchronized(lock) {
        segments.firstOrNull { it.index == segmentIndex }?.end ?: -1L
    }

    fun totalDownloaded(): Long = synchronized(lock) {
        segments.sumOf { it.downloaded }
    }

    fun allComplete(): Boolean = synchronized(lock) {
        segments.all { it.isComplete }
    }

    fun snapshot(): List<SegmentState> = synchronized(lock) {
        segments.sortedBy { it.start }.map { it.toState() }
    }

    fun segmentCount(): Int = synchronized(lock) {
        segments.size
    }

    fun splitCount(): Int = synchronized(lock) {
        splitCount
    }

    companion object {
        fun partition(totalBytes: Long, maxConnections: Int): List<SegmentState> {
            require(totalBytes > 0L) { "totalBytes must be positive" }
            require(maxConnections >= 1) { "maxConnections must be at least 1" }

            val count = minOf(maxConnections.toLong(), totalBytes).toInt()
            val baseSize = totalBytes / count
            val remainder = totalBytes % count

            val result = ArrayList<SegmentState>(count)
            var offset = 0L
            for (i in 0 until count) {
                val size = baseSize + if (i < remainder) 1L else 0L
                val end = offset + size - 1L
                result.add(SegmentState(index = i, start = offset, end = end, downloaded = 0L))
                offset = end + 1L
            }
            return result
        }

        fun isValidCoverage(segments: List<SegmentState>, totalBytes: Long): Boolean {
            if (totalBytes <= 0L || segments.isEmpty()) return false
            val sorted = segments.sortedBy { it.start }
            var expected = 0L
            for (seg in sorted) {
                if (seg.start != expected) return false
                if (seg.end < seg.start) return false
                expected = seg.end + 1L
            }
            return expected == totalBytes
        }
    }
}

