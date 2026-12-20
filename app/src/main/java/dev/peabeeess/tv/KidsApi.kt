package dev.peabeeess.tv

import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

/** Anonymous PBS KIDS on-demand listings. Ignore ads, promos and the live channel. */
object KidsApi {
    const val home = "/v2/kidspbsorg/home/?imgsizes=showLogo:88x88,showLogoSquare:100x100"
    const val asl = "american-sign-language-full-episodes"
    fun program(slug: String) = "/v2/kidspbsorg/programs/$slug/"

    private fun content(collections: JSONObject, key: String): List<JSONObject> {
        val items = collections.optJSONObject(key)?.optJSONArray("content") ?: return emptyList()
        return (0 until items.length()).mapNotNull(items::optJSONObject)
    }

    fun shows(json: String, web: List<Show>): List<Show> {
        val collections = JSONObject(json).getJSONObject("collections")
        val programs = collections.keys().asSequence().filter {
            it == "kids-show-spotlight" || it.startsWith("kids-programs-tier-")
        }.flatMap { content(collections, it) }.filter { it.str("content_type") == "program" }
        val byTitle = web.associateBy { normalized(it.title) }
        val byId = web.associateBy { it.id }
        val shows = programs.mapNotNull { item ->
            val slug = item.str("slug")
            val title = item.str("title")
            if (!slug.matches(Regex("[a-zA-Z0-9_-]+")) || title.isBlank() || slug == asl) return@mapNotNull null
            val path = program(slug)
            val webShow = byId[slug] ?: byTitle[normalized(title)]
            if (webShow != null) return@mapNotNull webShow.copy(api = path)
            val images = item.optJSONObject("images")
            fun art(key: String) = picture(images?.str(key).orEmpty())
            Show(slug, title, path, art("logo"), art("background").ifBlank { art("mezzanine_16x9") },
                art("color_logo"), api = path)
        }.toList()
        require(shows.isNotEmpty())
        return (shows + web).distinctBy { it.id }
    }

    data class Program(val description: String, val videos: List<Resolved>)

    fun parse(json: String, path: String, shows: List<Show>, now: Long): Program {
        val root = JSONObject(json)
        val keys = listOf("episodes", "clips", "promoted_content")
        val items = keys.flatMap { content(root.getJSONObject("collections"), it) }
        val byApi = shows.associateBy { it.api }
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US)
        fun timestamp(value: String): Long? =
            runCatching { date.parse(value.replace(Regex(":(..)$"), "$1"))?.time }.getOrNull()
        val videos = items.mapIndexedNotNull { rank, v ->
            val id = v.str("id")
            val title = v.str("title")
            val program = v.optJSONObject("program") ?: return@mapIndexedNotNull null
            if (v.str("content_type") != "video" || !id.matches(Regex("[0-9]+")) || title.isBlank()) return@mapIndexedNotNull null
            val series = byApi[KidsApi.program(program.str("slug"))] ?: byApi[path] ?: return@mapIndexedNotNull null
            val kind = when {
                v.optBoolean("is_movie") -> "movie"
                v.str("video_type") == "Episode" -> "fullEpisode"
                else -> "clip"
            }
            val expiry = v.str("expire_date")
            val end = if (expiry.isBlank()) Long.MAX_VALUE else timestamp(expiry) ?: return@mapIndexedNotNull null
            val video = Video("pbs-$id", title, path, series.id, series.title, kind,
                picture(v.optJSONObject("images")?.str("mezzanine").orEmpty()),
                v.str("description").ifBlank { v.str("short_description") }, v.optInt("duration"),
                (timestamp(v.str("air_date")) ?: 0L) / 1000, rank, expires = end, mediaId = id)
            val drm = v.optJSONObject("drm")
            val stream = v.str("URI").takeIf { uri ->
                end > now && drm != null && drm.keys().asSequence().all { drm.str(it).isBlank() } &&
                    uri.matches(Regex("https://urs[.]pbs[.]org/redirect/[a-zA-Z0-9_-]+/p/pbs-kids/"))
            }
            Resolved(video, stream)
        }.distinctBy { it.video.id }
        return Program(root.optJSONObject("object")?.str("short_description").orEmpty(), videos)
    }

    // A site's watch ID and the content API ID differ. Join only with PBS's own media ID.
    fun combine(api: List<Video>, web: List<Video>): List<Video> {
        val byMedia = web.filter { it.mediaId.isNotBlank() }.associateBy { it.mediaId }
        val merged = api.map { row ->
            val match = byMedia[row.mediaId] ?: return@map row
            match.copy(rank = row.rank, expires = minOf(match.expires, row.expires),
                kind = if (row.kind == "movie") row.kind else match.kind)
        }
        return (merged + web).distinctBy { it.id }.mapIndexed { i, item -> item.copy(rank = i) }
    }
}
