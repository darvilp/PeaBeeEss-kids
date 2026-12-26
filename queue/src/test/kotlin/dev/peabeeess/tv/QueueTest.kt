package dev.peabeeess.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QueueTest {
    private val first = Episode("a", "Sunrise", "Bounce", 2, 9)
    private val second = first.copy(id = "b", number = 10)
    private val last = first.copy(id = "c", season = 10, number = 1)

    @Test fun demoPlaysSunriseThenSunsetOnce() {
        val start = Queue.start(catalog, catalog.first(), 0)!!
        assertEquals("sunrise", start.current.id)
        val next = start.next(0)!!
        assertEquals("sunset", next.current.id)
        assertNull(next.next(0))
    }

    @Test fun ordersNumericallyAndStopsWithoutDuplicatesOrClips() {
        val records = listOf(last, second, first, second,
            first.copy(id = "other", show = "Different"),
            second.copy(id = "clip", fullLength = false))
        val queue = Queue.start(records, first, 0)!!
        assertEquals(first, queue.current)
        val next = queue.next(0)!!
        assertEquals(second, next.current)
        val end = next.next(0)!!
        assertEquals(last, end.current)
        assertNull(end.next(0))
    }

    @Test fun startingAtLastNeverWraps() {
        assertNull(Queue.start(listOf(first, second), second, 0)!!.next(0))
    }

    @Test fun skipsNewlyExpiredItemsAndRejectsUnavailableSelections() {
        val records = listOf(first, second.copy(expiresAtMillis = 3), last)
        assertEquals(last, Queue.start(records, first, 0)!!.next(3)!!.current)
        assertNull(Queue.start(records, second, 3))
        assertNull(Queue.start(emptyList(), first, 0))
    }
}
