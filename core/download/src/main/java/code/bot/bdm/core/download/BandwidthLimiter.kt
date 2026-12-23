package code.bot.bdm.core.download

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class BandwidthLimiter(
    @Volatile var bytesPerSecond: Long = 0L,
    private val clockNanos: () -> Long = System::nanoTime,
    private val sleeper: suspend (Long) -> Unit = { millis -> delay(millis) },
) {
    private val mutex = Mutex()
    private var nextAvailableNanos: Long = clockNanos()

    suspend fun acquire(bytes: Int) {
        if (bytes <= 0) return
        val limit = bytesPerSecond
        if (limit <= 0L) return

        val waitNanos = mutex.withLock {
            val now = clockNanos()
            val start = maxOf(now, nextAvailableNanos)
            val durationNanos = (bytes.toLong() * 1_000_000_000L) / limit
            nextAvailableNanos = start + durationNanos
            start - now
        }

        if (waitNanos > 0L) {
            val waitMillis = (waitNanos + 999_999L) / 1_000_000L
            if (waitMillis > 0L) {
                sleeper(waitMillis)
            }
        }
    }
}

