package dev.peabeeess.tv

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes

data class QueueSettings(
    val loop: Boolean = true,
    val order: EpisodeOrder = EpisodeOrder.Season,
    val limit: Int = 0
)

// One pass starting with the selected episode. Home can look ahead without
// starting a session or searching an endless queue of already watched items.
fun playlist(records: List<Video>, first: Video, rules: Rules, time: Long,
             settings: QueueSettings = QueueSettings()): List<Video> {
    if (!first.allowed(rules, time)) return emptyList()
    if (!first.episode || first.series.isBlank()) return listOf(first)
    val eligible = records.filter {
        it.series == first.series && it.signed == first.signed && it.episode && it.allowed(rules, time)
    }
    // A program sync during startup may have supplied better numbers and rank.
    val items = ordered((eligible + first).distinctListings(first.id), settings.order)
    val start = items.indexOfFirst { it.id == first.id }
    return if (settings.loop) items.drop(start) + items.take(start) else items.drop(start)
}

data class EpisodeQueue(val items: List<Video>, val settings: QueueSettings, val played: Int = 0) {
    val current get() = items.first()
    val repeating get() = settings.loop && played >= items.size
    val next: Video? get() = when {
        settings.limit > 0 && played + 1 >= settings.limit -> null
        items.size > 1 -> items[1]
        settings.loop && current.episode && current.series.isNotBlank() -> current
        else -> null
    }

    fun advance(): EpisodeQueue? {
        if (next == null) return null
        val rest = items.drop(1)
        return copy(items = if (settings.loop) rest + current else rest, played = played + 1)
    }

    // Never rotate an unavailable item back in, even with unlimited looping.
    fun skipUnavailable() = if (items.size > 1) copy(items = items.drop(1)) else null
}

fun demoVideos() = catalog.mapIndexed { index, e ->
    Video(e.id, e.title, "", "demo", "Bounce", "fullEpisode", "", "Local captioned test clip", 16, 0,
        rank = index, season = 1, number = e.number)
}

fun Resolved.media(): MediaItem {
    val builder = MediaItem.Builder().setMediaId(video.id).setMimeType(MimeTypes.APPLICATION_M3U8)
    if (stream != null) return builder.setUri(stream).build()
    require(BuildConfig.DEBUG && video.series == "demo" && video.id in setOf("sunrise", "sunset"))
    val base = "asset:///${video.id}/"
    val text = MediaItem.SubtitleConfiguration.Builder(Uri.parse(base + "en.vtt"))
        .setMimeType(MimeTypes.TEXT_VTT).setLanguage("en").build()
    return builder.setUri(base + "index.m3u8").setSubtitleConfigurations(listOf(text)).build()
}
