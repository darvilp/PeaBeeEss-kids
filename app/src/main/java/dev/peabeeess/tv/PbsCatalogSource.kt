package dev.peabeeess.tv

import org.json.JSONArray
import org.json.JSONObject
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class Listing(val shows: List<Show>, val videos: List<Video>, val description: String)
data class Resolved(val video: Video, val stream: String?)
data class Page(val text: String?, val tag: String)
class Unavailable : IOException()
class SlowDown(val waitSeconds: Long) : IOException()

internal fun JSONObject.str(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONObject.first(key: String) = optJSONArray(key)?.optJSONObject(0)
private fun JSONObject.art(key: String) = picture(first(key)?.str("url").orEmpty())
internal fun picture(url: String) = url.takeIf {
    it.startsWith("https://image.pbs.org/") || it.startsWith("https://cms-assets.prod.pbskids.org/") ||
        it.startsWith("https://image.pbskids.org/")
}.orEmpty()

private fun props(html: String): JSONObject {
    val tag = html.indexOf("""id="__NEXT_DATA__"""")
    require(tag >= 0)
    val start = html.indexOf('>', tag) + 1
    val body = html.substring(start, html.indexOf("</script>", start))
    return JSONObject(body).getJSONObject("props").getJSONObject("pageProps")
}

private val slug = Regex("[a-zA-Z0-9_-]+")
private val digits = Regex("[0-9]+")
private fun JSONObject.video(rank: Int): Video? {
    val asset = optJSONObject("mediaManagerAsset") ?: return null
    val series = first("properties") ?: return null
    val id = str("id")
    val name = str("slug")
    if (!digits.matches(id) || !slug.matches(name) || str("title").isBlank()) return null
    val image = art("posterImage").ifEmpty { picture(asset.first("images")?.str("image").orEmpty()) }
    return Video(id, str("title"), "/videos/watch/$name/$id", series.str("slug"), series.str("title"),
        str("videoType"), image, asset.str("description_long").ifEmpty { asset.str("description_short") },
        asset.optInt("duration"), asset.optLong("premiered_on"), rank, asset.optInt("season_number"),
        asset.optInt("episode_number"), optLong("expiryDate").takeIf { it > 0 }?.times(1000) ?: Long.MAX_VALUE,
        mediaId = asset.str("legacy_tp_media_id"))
}

private fun elements(xml: String, name: String): List<Element> {
    require(!xml.contains("<!DOCTYPE", ignoreCase = true))
    val factory = DocumentBuilderFactory.newInstance()
    factory.isExpandEntityReferences = false
    val nodes = factory.newDocumentBuilder().parse(xml.byteInputStream()).getElementsByTagName(name)
    return List(nodes.length) { nodes.item(it) as Element }
}

object PbsCatalogSource {
    fun get(path: String, tag: String = ""): Page {
        val base = when {
            path == KidsApi.home || path.matches(Regex("/v2/kidspbsorg/programs/[a-zA-Z0-9_-]+/")) ->
                "https://content.services.pbskids.org"
            path == "/videos" || path.startsWith("/videos/") || path.startsWith("/sitemap") -> "https://pbskids.org"
            else -> error("Unknown catalog path")
        }
        return request(URL(base + path), tag)
    }

    fun graph(query: String): String {
        val body = JSONObject().put("query", query).toString().toByteArray()
        return request(URL("https://graph.services.pbskids.org/graphql"), "", body).text
            ?: throw IOException("Missing metadata")
    }

    private fun request(url: URL, tag: String, body: ByteArray? = null): Page {
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = if (body == null) 12000 else 2500
            conn.readTimeout = if (body == null) 20000 else 3500
            conn.setRequestProperty("User-Agent", "PeaBeeEss-Kids-TV")
            if (tag.isNotBlank()) conn.setRequestProperty("If-None-Match", tag)
            if (body != null) {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.setFixedLengthStreamingMode(body.size)
                conn.outputStream.use { it.write(body) }
            }
            when (conn.responseCode) {
                304 -> return Page(null, tag)
                404, 410 -> throw Unavailable()
                429, 503 -> throw SlowDown(conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 300)
                200 -> Unit
                else -> throw IOException("PBS unavailable (${conn.responseCode})")
            }
            val text = conn.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(16384)
                buildString {
                    while (true) {
                        val count = reader.read(buffer)
                        if (count < 0) break
                        require(length + count < (if (body == null) 8_000_000 else 512_000))
                        append(buffer, 0, count)
                    }
                }
            }
            return Page(text, conn.getHeaderField("ETag").orEmpty())
        } finally {
            conn.disconnect()
        }
    }

    fun listing(html: String): Listing {
        val page = props(html).getJSONObject("pageData")
        val shows = linkedMapOf<String, Show>()
        val videos = linkedMapOf<String, Video>()
        fun visit(node: Any?) {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i))
                is JSONObject -> when (node.str("__typename")) {
                    "PropertiesNavBannerCard" -> {
                        val item = node.first("property") ?: return
                        val path = node.first("target")?.str("uri") ?: return
                        val id = item.str("slug")
                        if (id.isNotBlank() && path.split("/").all(slug::matches)) {
                            shows[id] = Show(id, item.str("title"), "/videos/$path", item.art("characterImage"),
                                item.art("characterImageBackground"), item.art("navigationCardLogo").ifEmpty { item.art("logo") })
                        }
                    }
                    "PbsKidsVideo" -> node.video(videos.size)?.let { if (it.id !in videos) videos[it.id] = it }
                    else -> node.keys().forEach { visit(node.opt(it)) }
                }
            }
        }
        visit(page.opt("bodyContentModules"))
        visit(page.opt("mastheadContentModules"))
        require(shows.isNotEmpty() || videos.isNotEmpty())
        return Listing(shows.values.toList(), videos.values.toList(), page.str("shortDescriptionPlainText"))
    }

    fun sitemapPages(xml: String) = elements(xml, "loc")
        .map { it.textContent.removePrefix("https://pbskids.org") }
        .filter { it.matches(Regex("/sitemap/videos/[0-9]+[.]xml")) }.distinct().also { require(it.isNotEmpty()) }

    fun sitemap(xml: String): List<Video> {
        val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val rows = elements(xml, "url")
        require(rows.isNotEmpty())
        return rows.mapNotNull { row ->
            fun tag(key: String) = row.getElementsByTagName("video:$key").item(0)?.textContent.orEmpty()
            val path = tag("player_loc").removePrefix("https://pbskids.org")
            if (!path.matches(Regex("/videos/watch/[a-zA-Z0-9_-]+/[0-9]+")) ||
                tag("live") != "no" || tag("requires_subscription") != "no" || tag("title").isBlank()) return@mapNotNull null
            fun timestamp(key: String) = runCatching { date.parse(tag(key))?.time }.getOrNull()
            Video(path.substringAfterLast('/'), tag("title"), path, "", "", "video",
                picture(tag("thumbnail_loc")), tag("description"), tag("duration").toIntOrNull() ?: 0,
                (timestamp("publication_date") ?: 0) / 1000, expires = timestamp("expiration_date") ?: Long.MAX_VALUE)
        }
    }
}

object PlaybackResolver {
    // PBS supplies both formats. Pass the exact URL through to preserve its access checks.
    private val redirect = Regex("https://urs[.]pbs[.]org/redirect/[a-zA-Z0-9_-]+/(?:p/pbs-kids/)?")

    fun isRedirect(url: String) = redirect.matches(url)

    fun parse(html: String, previous: Video, now: Long): Resolved {
        val item = props(html).getJSONObject("videoData")
        val fresh = item.video(previous.rank) ?: throw Unavailable()
        require(fresh.id == previous.id)
        val video = fresh.copy(art = fresh.art.ifEmpty { previous.art }, date = previous.date, checked = now)
        val asset = item.getJSONObject("mediaManagerAsset")
        if (asset.optBoolean("drm_enabled", true) || video.expires <= now) return Resolved(video, null)
        val files = asset.optJSONArray("videos") ?: return Resolved(video, null)
        for (i in 0 until files.length()) {
            val file = files.getJSONObject(i)
            if (!file.str("profile").startsWith("hls-") || file.str("widevine_license").isNotBlank() ||
                file.str("fairplay_license").isNotBlank()) continue
            val url = file.str("url")
            if (isRedirect(url)) return Resolved(video, url)
        }
        return Resolved(video, null)
    }
}
