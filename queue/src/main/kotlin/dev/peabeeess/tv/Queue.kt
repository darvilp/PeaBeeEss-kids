package dev.peabeeess.tv

data class Episode(
    val id: String,
    val title: String,
    val show: String,
    val season: Int,
    val number: Int,
    val expiresAtMillis: Long = Long.MAX_VALUE,
    val fullLength: Boolean = true,
    val hlsUrl: String? = null,
)

fun episodes(records: List<Episode>, show: String, now: Long): List<Episode> =
    records.filter { it.show == show && it.fullLength && it.expiresAtMillis > now }
        .distinctBy { it.id }
        .sortedWith(compareBy(Episode::season, Episode::number, Episode::id))

// Each explicit selection creates a finite suffix. Advancing can only shorten it.
class Queue private constructor(private val remaining: List<Episode>) {
    val current get() = remaining.first()

    fun next(now: Long): Queue? = from(remaining.drop(1).filter { it.expiresAtMillis > now })

    companion object {
        fun start(records: List<Episode>, selected: Episode, now: Long): Queue? =
            from(episodes(records, selected.show, now).dropWhile { it.id != selected.id })

        private fun from(items: List<Episode>) = if (items.isEmpty()) null else Queue(items)
    }
}

val catalog = listOf(
    Episode("sunrise", "Sunrise", "Bounce", 1, 1),
    Episode("sunset", "Sunset", "Bounce", 1, 2),
)
