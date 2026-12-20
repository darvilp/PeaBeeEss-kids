package dev.peabeeess.tv

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes

fun playlist(records: List<Video>, first: Video, rules: Rules, time: Long, limit: Int): List<Video> {
    if (!first.allowed(rules, time)) return emptyList()
    if (!first.episode || first.series.isEmpty()) return listOf(first)
    val items = ordered((records.filter {
        it.series == first.series && it.signed == first.signed && it.episode && it.allowed(rules, time)
    }.map { if (it.id == first.id) first else it } + first).distinctListings(first.id))
    val suffix = items.dropWhile { it.id != first.id }
    return if (limit in 1..3) suffix.take(limit) else suffix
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
