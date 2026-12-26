package dev.peabeeess.tv

import java.net.URI

// Two manually verified, consecutive public HLS entries supplied to a debug device.
fun playbackSample(lines: List<String>, now: Long): List<Episode> {
    require(lines.size == 2)
    val items = lines.map { line ->
        val fields = line.split('\t')
        require(fields.size == 7)
        val (id, title, show, season, number) = fields
        val expiry = fields[5].toLong()
        val uri = URI(fields[6])
        require(uri.scheme == "https" && uri.rawAuthority == "urs.pbs.org")
        require(uri.path.startsWith("/redirect/") && uri.path.endsWith("/p/pbs-kids/"))
        require(expiry > now && id.isNotBlank() && title.isNotBlank() && show.isNotBlank())
        Episode(id, title, show, season.toInt(), number.toInt(), expiry, hlsUrl = fields[6])
    }
    val (first, second) = items
    require(first.id != second.id && first.hlsUrl != second.hlsUrl)
    require(first.show == second.show && first.season == second.season && second.number == first.number + 1)
    return items
}
