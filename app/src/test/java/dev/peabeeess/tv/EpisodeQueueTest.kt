package dev.peabeeess.tv

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.*
import org.junit.Test

class EpisodeQueueTest {
    private val one = demoVideos().first().copy(rank = 2, number = 1)
    private val two = one.copy(id = "two", rank = 0, number = 2)
    private val ten = one.copy(id = "ten", rank = 1, number = 10)
    private val season2 = one.copy(id = "s2", season = 2, rank = 3)
    private val show = listOf(two, ten, one, season2)

    private fun session(start: Video, settings: QueueSettings = QueueSettings(), videos: List<Video> = show) =
        EpisodeQueue(playlist(videos, start, Rules(), 1, settings), settings)

    private fun EpisodeQueue.sequence(count: Int) =
        generateSequence(this) { it.advance() }.take(count).map { it.current }.toList()

    @Test fun defaultLoopsAcrossSeasonsStartingAtSelection() {
        val defaults = emptyPreferences().queueSettings
        assertEquals(QueueSettings(loop = true, order = EpisodeOrder.Season, limit = 0), defaults)
        val queue = session(ten, defaults)
        assertEquals(listOf(ten, season2, one, two, ten, season2, one), queue.sequence(7))
        assertEquals(one, queue.advance()!!.next)
        assertFalse(queue.advance()!!.advance()!!.repeating)
    }

    @Test fun nativeOrderUsesProgramRankAndStopsWhenLoopDisabled() {
        val prefs = preferencesOf(Options.pbsOrder to true, Options.loop to false)
        val queue = session(ten.copy(rank = 0), prefs.queueSettings)
        assertEquals(listOf(ten, one, season2), queue.sequence(9))
        assertNull(queue.advance()!!.advance()!!.next)
        assertEquals(listOf(season2, two, ten, one),
            session(season2, prefs.queueSettings.copy(loop = true)).sequence(4))
        assertNull(session(season2, QueueSettings(loop = false)).advance())
    }

    @Test fun unnumberedItemsAndTiesKeepPbsOrder() {
        val a = one.copy(id = "a", rank = 1, season = 0)
        val b = one.copy(id = "b", rank = 0, number = 0)
        val tie = one.copy(id = "tie", rank = 1)
        val mixed = listOf(a, ten, one, b, two, tie)
        assertEquals(listOf(tie, one, two, ten, b, a), ordered(mixed, EpisodeOrder.Season))
        assertEquals(listOf(b, a), ordered(listOf(a, b), EpisodeOrder.Season))
    }

    @Test fun limitsIncludeSelectedEpisodeAndDoNotResetAtWrap() {
        val settings = preferencesOf(Options.limit to 3).queueSettings
        assertEquals(listOf(season2, one, two), session(season2, settings).sequence(5))
        assertNull(session(one, settings.copy(limit = 1)).next)
        val only = session(one, settings, listOf(one))
        assertTrue(only.advance()!!.repeating)
        assertEquals(listOf(one, one, one), only.sequence(5))
    }

    @Test fun standaloneVideosNeverRepeat() {
        for (item in listOf(one.copy(series = ""), one.copy(kind = "clip"),
            one.copy(kind = "movie"), one.copy(kind = "podcast"))) {
            assertNull(session(item).advance())
        }
    }

    @Test fun staleEpisodesAreRemovedWithoutBurningLimitOrRetryingForever() {
        val wrapped = session(season2, QueueSettings(limit = 3)).advance()!!
        val skipped = wrapped.skipUnavailable()!!
        assertEquals(listOf(two, ten), skipped.sequence(6))
        assertNull(skipped.skipUnavailable()!!.skipUnavailable()!!.skipUnavailable())
    }

    @Test fun wrappedQueueStaysInEditionAndShow() {
        val signed = one.copy(id = "asl1", words = "first asl")
        val last = two.copy(id = "asl2", words = "second asl")
        val videos = show + listOf(signed, last, signed, signed.copy(id = "expired", expires = 1),
            signed.copy(id = "other", series = "elsewhere"))
        assertEquals(listOf(last, signed, last), session(last, videos = videos).sequence(3))
    }
}
