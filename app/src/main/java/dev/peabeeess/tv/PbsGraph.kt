package dev.peabeeess.tv

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

/**
 * Add metadata to an existing program list. No discovery, availability or playback
 * decisions are delegated to GraphQL. Call on the IO dispatcher.
 */
internal class PbsGraph(
    private val post: (String) -> String = PbsCatalogSource::graph,
    private val clock: () -> Long = ::now,
    private val beforeRequest: suspend () -> Unit = {}
) {
    // Isolate outages and Retry-After from the main catalog and playback hosts.
    @Volatile private var retryAt = 0L
    val available get() = clock() >= retryAt

    private suspend fun query(document: String): JSONObject? {
        currentCoroutineContext().ensureActive()
        if (!available) return null
        return try {
            beforeRequest()
            if (!available) return null
            val result = JSONObject(post(document))
            // A field-level error can coexist with valid results for other IDs.
            result.optJSONObject("data")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val pause = if (e is SlowDown) e.waitSeconds.coerceIn(60L, 86400L) else 300L
            retryAt = clock() + pause * 1000
            null
        }
    }

    suspend fun enrich(show: Show, rows: List<Video>): List<Video> {
        val slug = program.matchEntire(show.api)?.groupValues?.get(1) ?: return rows
        val started = clock()
        val episodes = rows.filter {
            it.series == show.id && it.episode && it.expires > started && numeric.matches(it.mediaId)
        }
        if (episodes.isEmpty()) return rows

        // The REST Episode bucket also contains shorts and podcasts. The watch
        // pages already have a specific type. Only ask for types on API-only rows.
        val metadata = mutableMapOf<String, Metadata>()
        val ids = episodes.filter { it.path == show.api }.map { it.mediaId }.distinct()
        for (batch in ids.take(80).chunked(10)) {
            if (!available || clock() - started >= 12_000) break
            val fields = batch.mapIndexed { i, id ->
                """v$i: getVideoByTpMediaId(tpMediaId: "$id") {
                    videoType mediaManagerAsset { legacy_tp_media_id season_number episode_number }
                }"""
            }
            val data = query(fields.joinToString("\n", "query VideoTypes {\n", "\n}")) ?: break
            for ((i, id) in batch.withIndex()) {
                val video = data.optJSONObject("v$i") ?: continue
                val asset = video.optJSONObject("mediaManagerAsset") ?: continue
                if (asset.str("legacy_tp_media_id") != id) continue
                val kind = video.str("videoType").takeIf { it in knownTypes } ?: continue
                metadata[id] = asset.metadata(kind)
            }
        }

        // A single search page normally covers the whole show. Never infer
        // a video's type from full_length, which includes numbered podcasts.
        val wanted = episodes.filter { !it.numbered && it.path.startsWith("/videos/") }
            .mapTo(mutableSetOf()) { it.mediaId }
        for (page in 1..8) {
            if (wanted.isEmpty() || !available || clock() - started >= 12_000) break
            val data = query("""query EpisodeNumbers {
                mediaManagerVideoSearch(showSlug: "$slug", type: "full_length",
                    available: "public", page: $page, pageSize: 50) {
                    legacy_tp_media_id season_number episode_number
                }
            }""") ?: break
            val matches = data.optJSONArray("mediaManagerVideoSearch") ?: break
            for (i in 0 until matches.length()) {
                val asset = matches.optJSONObject(i) ?: continue
                val id = asset.str("legacy_tp_media_id")
                if (wanted.remove(id) && id !in metadata) metadata[id] = asset.metadata(null)
            }
            if (matches.length() < 50) break
        }
        return rows.map { row ->
            val info = metadata[row.mediaId]
            if (info == null || row.series != show.id || !row.episode) row
            else {
                val kind = if (row.path == show.api) info.type ?: row.kind else row.kind
                val numbered = kind == "fullEpisode" && info.season > 0 && info.episode > 0 && !row.numbered
                row.copy(kind = kind, season = if (numbered) info.season else row.season,
                    number = if (numbered) info.episode else row.number)
            }
        }
    }

    private data class Metadata(val type: String?, val season: Int, val episode: Int)
    private fun JSONObject.metadata(type: String?) = Metadata(type, optInt("season_number"), optInt("episode_number"))

    private companion object {
        val program = Regex("/v2/kidspbsorg/programs/([a-zA-Z0-9_-]+)/")
        val numeric = Regex("[0-9]{1,20}")
        val knownTypes = setOf("fullEpisode", "movie", "podcast", "clip", "short", "music", "gameplay", "promo")
    }
}
