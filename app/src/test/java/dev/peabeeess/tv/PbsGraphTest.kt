package dev.peabeeess.tv

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class PbsGraphTest {
    private val path = KidsApi.program("sample-show")
    private val show = Show("series", "Sample", "/videos/sample", "", "", "", api = path)
    private fun video(id: String, api: Boolean = false, title: String = "Story $id") =
        Video(if (api) "pbs-$id" else "web-$id", title, if (api) path else "/videos/watch/story/$id",
            show.id, show.title, "fullEpisode", "", "", 1200, 0, rank = id.toInt(), mediaId = id)

    private fun asset(id: Int, n: Int) =
        """{"legacy_tp_media_id":"$id","season_number":1,"episode_number":$n}"""
    private fun detail(id: Int, n: Int, type: String) =
        """{"videoType":"$type","mediaManagerAsset":${asset(id,n)}}"""
    private fun results(items: String) = """{"data":{"mediaManagerVideoSearch":[$items]}}"""

    @Test fun joinsByMediaIdAndKeepsNumberedPodcastsOutOfQueue() = runBlocking {
        val graph = PbsGraph(post = { query ->
            if ("VideoTypes" in query) {
                """{"data":{"v0":${detail(3, 2, "podcast")},"v1":${detail(4, 3, "short")}}}"""
            } else results("${asset(2, 1)},${asset(1, 4)},${asset(3, 2)},${asset(900, 8)}")
        })
        val input = listOf(video("1"), video("2"), video("3", true), video("4", true))
        val rows = graph.enrich(show, input)
        assertEquals(input.map { it.id }, rows.map { it.id })
        assertEquals(listOf("fullEpisode", "fullEpisode", "podcast", "short"), rows.map { it.kind })
        assertEquals(listOf(4, 1, 0, 0), rows.map { it.number })
        assertEquals(rows.take(2), rows.filter { it.allowed(Rules(full = true), 1) })
        assertEquals(listOf(rows[1], rows[0]), playlist(rows, rows[1], Rules(), 1, 0))
        assertEquals(listOf(rows[2]), playlist(rows, rows[2], Rules(), 1, 0))
    }

    @Test fun missingGraphServiceUsesOriginalListingsAndOrder() = runBlocking {
        val rows = listOf(video("1"), video("2", true))
        val failures = listOf<(String) -> String>(
            { throw SocketTimeoutException() }, { throw IOException("offline") }, { "<html>" },
            { """{"errors":[{"message":"invalid field"}],"data":null}""" }, { "{}" }
        )
        for (fail in failures) {
            val fallback = PbsGraph(post = fail).enrich(show, rows)
            assertEquals(rows, fallback)
            assertEquals(rows, playlist(fallback, rows.first(), Rules(), 1, 0))
        }
    }

    @Test fun partialResultsAreScopedToTheCorrectEditionAndIdentity() = runBlocking {
        val standard = video("1", true, "Day One")
        val signed = video("2", true, "Day One (ASL)")
        val moved = video("3", true)
        val graph = PbsGraph(post = {
            """{"data":{"v0":${detail(1, 1, "fullEpisode")},"v1":null,"v2":${detail(1, 2, "clip")}},
              "errors":[{"path":["v1"]}]}"""
        })
        val rows = graph.enrich(show, listOf(standard, signed, moved))
        assertEquals(listOf(standard.copy(season = 1, number = 1), signed, moved), rows)
        assertEquals(signed, alternate(rows.first(), rows, Rules(), 1))
        assertEquals(listOf(signed), playlist(rows, signed, Rules(), 1, 0))
    }

    @Test fun onlyLookupMissingDataForValidActiveEpisodes() = runBlocking {
        val input = listOf(video("1").copy(kind = "clip"), video("2").copy(expires = 10),
            video("3").copy(series = "other"), video("4").copy(mediaId = "bad"),
            video("5").copy(season = 3, number = 7))
        val graph = PbsGraph({ throw AssertionError("unexpected request") }, { 10L })
        assertEquals(input, graph.enrich(show, input))
        assertEquals(input, graph.enrich(show.copy(api = "/untrusted"), input))
    }

    @Test fun paginationAndBatchingAreBounded() = runBlocking {
        val docs = mutableListOf<String>()
        val graph = PbsGraph(post = { doc ->
            docs.add(doc)
            when {
                "VideoTypes" in doc -> """{"data":{}}"""
                "page: 1," in doc -> results((1..50).joinToString(",") { asset(it, it) })
                else -> results(asset(51,51))
            }
        })
        val rows = graph.enrich(show, (1..62).map { video(it.toString(), it > 51) })
        assertEquals(51, rows.count { it.numbered })
        assertEquals(4, docs.size)
        assertEquals(10, Regex("getVideoByTpMediaId").findAll(docs[0]).count())
        assertTrue("page: 2," in docs.last())
    }

    @Test fun numberedAslEditionWinsOverAnIncompleteWebsiteDuplicate() {
        val signed = video("5", true, "First Snow (ASL)").copy(art = "poster", season = 1, number = 2)
        val web = signed.copy(id = "web-5", path = "/videos/watch/snow/5", mediaId = "", number = 0)
        val records = listOf(web, signed)
        assertEquals(listOf(signed), records.distinctListings())
        assertEquals(listOf(web), records.distinctListings(web.id))
        assertEquals(listOf(signed), playlist(records, signed, Rules(edition = Edition.Signed), 0, 0))
    }

    @Test fun respectsBackoffAndNeverSwallowsCancellation() = runBlocking {
        var time = 0L
        var requests = 0
        val graph = PbsGraph({ requests++; throw SlowDown(90) }, { time })
        val rows = listOf(video("1"), video("2", true))
        assertEquals(rows, graph.enrich(show, rows))
        time = 89999
        assertEquals(rows, graph.enrich(show, rows))
        assertEquals(1, requests)
        time++
        graph.enrich(show, rows)
        assertEquals(2, requests)
        val cancel = PbsGraph(post = { throw CancellationException() })
        try {
            cancel.enrich(show, rows)
            fail("Expected cancellation")
        } catch (_: CancellationException) { }
    }

    @Test fun playbackRefreshKeepsNumbersAndClassificationWithoutRevivingExpiredContent() {
        val rest = video("1", true).copy(expires = 500)
        val old = rest.copy(season = 4, number = 2, expires = 999)
        val refreshed = rest.withKnownMetadata(old)
        assertEquals(old.copy(expires = 500), refreshed)
        assertFalse(refreshed.allowed(Rules(), 500))
        assertEquals("podcast", rest.withKnownMetadata(rest.copy(kind = "podcast")).kind)
        assertEquals(rest, rest.withKnownMetadata(old.copy(mediaId = "42")))
        assertEquals(rest, rest.withKnownMetadata(old.copy(series = "other")))
    }
}
