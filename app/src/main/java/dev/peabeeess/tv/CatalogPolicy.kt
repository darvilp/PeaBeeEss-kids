package dev.peabeeess.tv

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal const val DAY = 86_400_000L
internal const val HOME_TTL = DAY / 4

internal fun Sync?.freshAt(time: Long, ttl: Long = DAY) =
    this != null && time - updated in 0 until ttl

// Serialize reservations across REST, website and GraphQL. Delay is cancellable.
// The actual network call is outside the lock, so a slow response cannot stall browsing.
internal class CatalogPacer(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleep: suspend (Long) -> Unit = { delay(it) }
) {
    private val lock = Mutex()
    private var last: Long? = null

    suspend fun awaitTurn() = lock.withLock {
        last?.let {
            val remaining = 1_000L - (clock() - it)
            if (remaining > 0) sleep(remaining)
        }
        last = clock()
    }
}
