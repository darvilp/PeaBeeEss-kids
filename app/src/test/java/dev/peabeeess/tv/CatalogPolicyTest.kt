package dev.peabeeess.tv

import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class CatalogPolicyTest {
    @Test fun coldStartAndClockChangesCannotPinStaleData() {
        val cached = Sync("example", 9, "")
        assertFalse(null.freshAt(9))
        assertFalse(cached.freshAt(8))
        assertTrue(cached.freshAt(9 + HOME_TTL - 1, HOME_TTL))
        assertFalse(cached.freshAt(9 + HOME_TTL, HOME_TTL))
        assertTrue(cached.freshAt(9 + HOME_TTL))
        assertFalse(cached.freshAt(9 + DAY))
    }

    @Test fun concurrentRequestsGetSeparateSlotsAndIdleTimeCounts() = runBlocking {
        var time = 0L
        val starts = mutableListOf<Long>()
        val pacer = CatalogPacer({ time }) { yield(); time += it }
        List(3) { launch { pacer.awaitTurn(); starts += time } }.joinAll()
        assertEquals(listOf(0L, 1000L, 2000L), starts)
        time += 250
        pacer.awaitTurn()
        assertEquals(3000L, time)
        time += 1500
        pacer.awaitTurn()
        assertEquals(4500L, time)
    }

    @Test fun graphBatchesUseSameGateAndBackOffAfterRateLimit() = runBlocking {
        var requests = 0
        val graph = PbsGraph(post = { throw SlowDown(300) }, beforeRequest = { requests++ })
        val path = KidsApi.program("test")
        val show = Show("sample", "Sample", path, "", "", "", api = path)
        val input = demoVideos().map { it.copy(series = show.id, mediaId = it.number.toString(), path = path) }
        repeat(2) { assertEquals(input, graph.enrich(show, input)) }
        assertEquals(1, requests)
    }
}
