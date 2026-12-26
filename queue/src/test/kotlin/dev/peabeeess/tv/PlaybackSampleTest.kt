package dev.peabeeess.tv

import org.junit.Assert.*
import org.junit.Test

class PlaybackSampleTest {
    private fun row(n: Int) =
        "$n\tDemo $n\tSynthetic\t1\t$n\t100\thttps://urs.pbs.org/redirect/fake$n/p/pbs-kids/"

    @Test fun preservesRedirectAndChecksExpiryAgainAtNext() {
        val items = playbackSample(listOf(row(1), row(2)), 0)
        val queue = Queue.start(items, items.first(), 0)!!
        assertEquals(row(2).substringAfterLast('\t'), queue.next(99)!!.current.hlsUrl)
        assertNull(queue.next(100))
    }

    @Test fun rejectsInvalidSamples() {
        for (bad in listOf(row(1), row(3), row(2).replace("https:", "http:"),
            row(2).replace("pbs.org", "pbs.org.example"), "broken")) {
            assertThrows(IllegalArgumentException::class.java) {
                playbackSample(listOf(row(1), bad), 0)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            playbackSample(listOf(row(1), row(2)), 100)
        }
    }
}
