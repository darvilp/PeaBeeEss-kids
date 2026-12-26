package dev.peabeeess.tv

import androidx.room.*
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.flow.Flow

@Entity
data class Show(
    @PrimaryKey val id: String, val title: String, val path: String, val art: String,
    val background: String, val logo: String, val description: String = "", @ColumnInfo(defaultValue = "''") val api: String = ""
)

val Show.key get() = api.ifBlank { path }

fun normalized(text: String): String = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("[\\p{Mn}'’]"), "").replace(Regex("[^\\p{L}\\p{Nd}]+"), " ").trim()

@Entity(indices = [Index("series"), Index("date")])
data class Video(
    @PrimaryKey val id: String, val title: String, val path: String, val series: String,
    val show: String, val kind: String, val art: String, val summary: String,
    val duration: Int, val date: Long, val rank: Int = Int.MAX_VALUE,
    val season: Int = 0, val number: Int = 0, val expires: Long = Long.MAX_VALUE,
    val checked: Long = 0, val words: String = normalized(title),
    @ColumnInfo(defaultValue = "''") val mediaId: String = ""
) {
    val signed get() = words.endsWith(" asl") || words.endsWith(" american sign language")
    val baseTitle get() = words.removeSuffix(" asl").removeSuffix(" american sign language").trim()
    val episode get() = kind == "fullEpisode"
    val numbered get() = season > 0 && number > 0
    val label get() = (if (signed) "ASL  ·  " else "") + when {
        numbered && episode -> "S$season · E$number"
        episode -> "Full episode"
        else -> kind.replaceFirstChar { it.uppercase() }
    }
    val time get() = if (duration > 0) "   ·   ${(duration + 59) / 60} min" else ""
    fun allowed(policy: Rules, now: Long) = expires > now &&
        policy.edition.includes(signed) && (!policy.full || episode) && series !in policy.hidden &&
        (series.isNotEmpty() || policy.hidden.isEmpty())
}

// A later REST response (including at Play) may only say "Episode" and
// omit both numbers. Retain the specific metadata without carrying over URLs,
// expiration or other availability information.
fun Video.withKnownMetadata(old: Video?): Video {
    if (old == null || old.id != id || old.series != series ||
        (mediaId.isNotEmpty() && old.mediaId.isNotEmpty() && mediaId != old.mediaId)) return this
    val type = if (episode && path.startsWith("/v2/") && !old.episode && old.kind != "video") old.kind else kind
    val fill = type == "fullEpisode" && !numbered && old.numbered
    return copy(kind = type, season = if (fill) old.season else season, number = if (fill) old.number else number,
        mediaId = mediaId.ifBlank { old.mediaId })
}

@Fts4(contentEntity = Video::class)
@Entity
data class Titles(val words: String)

@Entity
data class Mark(@PrimaryKey val id: String, val favorite: Boolean = false, val position: Long = 0,
                val watched: Boolean = false, val touched: Long = 0)

@Entity(primaryKeys = ["collection", "mediaId"])
data class Membership(val collection: String, val mediaId: String, val ordinal: Int)

@Entity
data class Sync(@PrimaryKey val path: String, val updated: Long, val tag: String)

enum class Edition(val title: String) {
    All("All videos"), Signed("ASL only"), Standard("Hide ASL");
    fun includes(signed: Boolean) = this == All || (this == Signed) == signed
    fun next() = entries[(ordinal + 1) % entries.size]
}

data class Rules(val full: Boolean = false, val hidden: Set<String> = emptySet(), val edition: Edition = Edition.All)

// Sitemaps may omit both program and media IDs. Collapse only matching public
// listings in the UI. Keep the underlying bookmarks and distinct known IDs intact.
fun List<Video>.distinctListings(preferred: String? = null): List<Video> {
    val known = filter { it.series.isNotBlank() }
    val media = known.filter { it.mediaId.isNotBlank() }.groupBy { it.mediaId }
    val artwork = known.filter { it.art.isNotBlank() && it.duration > 0 }
        .groupBy { Triple(it.art, it.words, it.duration) }
    return distinctBy { it.id }.filter { entry ->
        if (entry.id == preferred) return@filter true
        val matches = artwork[Triple(entry.art, entry.words, entry.duration)].orEmpty()
        if (entry.series.isBlank()) return@filter matches.isEmpty()
        val same = matches.filter {
            it.series == entry.series && it.kind == entry.kind &&
                (it.mediaId.isBlank() || entry.mediaId.isBlank() || it.mediaId == entry.mediaId)
        }
        val candidates = media[entry.mediaId].orEmpty() + same
        if (candidates.any { it.id == preferred }) return@filter false
        // Prefer a numbered edition when the matching website card has no
        // episode number. Preserve a specific starting ID chosen by the user.
        if (entry.id.startsWith("pbs-")) {
            candidates.none { !it.id.startsWith("pbs-") && (it.numbered || !entry.numbered) }
        } else {
            entry.numbered || candidates.none { it.id.startsWith("pbs-") && it.numbered }
        }
    }
}

fun alternate(video: Video, items: List<Video>, policy: Rules, time: Long): Video? {
    if (video.series.isBlank() || policy.edition != Edition.All) return null
    return items.singleOrNull {
        it.id != video.id && it.series == video.series && it.kind == video.kind &&
            it.signed != video.signed && it.baseTitle == video.baseTitle && it.allowed(policy, time) &&
            (!it.numbered || !video.numbered || (it.season == video.season && it.number == video.number))
    }
}

enum class EpisodeOrder(val title: String) {
    Season("Season & episode"), Pbs("PBS order")
}

fun ordered(videos: List<Video>, order: EpisodeOrder): List<Video> {
    val distinct = videos.distinctBy { it.id }
    if (order == EpisodeOrder.Pbs) return distinct.sortedBy { it.rank }
    // Missing numbers shouldn't change the sequence of the numbered episodes.
    val (numbered, extras) = distinct.partition { it.numbered }
    return numbered.sortedWith(compareBy(Video::season, Video::number, Video::rank)) +
        extras.sortedBy { it.rank }
}

fun searchQuery(input: String) = normalized(input).split(' ').filter { it.isNotEmpty() }
    .take(8).joinToString(" ") { "$it*" }

@Dao
abstract class LibraryDao {
    @Query("SELECT * FROM Show ORDER BY title COLLATE NOCASE") abstract fun shows(): Flow<List<Show>>
    @Query("SELECT * FROM Show ORDER BY title COLLATE NOCASE") abstract suspend fun all(): List<Show>
    @Query("DELETE FROM Show WHERE id NOT IN (:ids)") abstract suspend fun prune(ids: List<String>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun saveShows(rows: List<Show>)
    @Query("SELECT * FROM Video WHERE id=:id") abstract suspend fun video(id: String): Video?
    @Query("SELECT * FROM Video WHERE series=:id ORDER BY rank") abstract suspend fun series(id: String): List<Video>
    @Query("SELECT v.* FROM Video v JOIN Membership m ON v.id=m.mediaId WHERE m.collection=:id ORDER BY m.ordinal")
    abstract suspend fun members(id: String): List<Video>
    @Query("DELETE FROM Membership WHERE collection=:id") abstract suspend fun removeLinks(id: String)
    @Insert abstract suspend fun link(rows: List<Membership>)

    @Transaction
    open suspend fun collection(id: String, videos: List<Video>) {
        removeLinks(id)
        gaps(videos)
        link(videos.mapIndexed { index, v -> Membership(id, v.id, index) })
    }

    @Transaction
    open suspend fun pageVideos(id: String): List<Video> =
        members(id).mapIndexed { index, v -> v.copy(rank = index) }.ifEmpty { series(id) }

    @Query("SELECT * FROM Video WHERE id IN (:ids)") abstract suspend fun lookup(ids: List<String>): List<Video>
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun save(rows: List<Video>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun gaps(rows: List<Video>)
    @Query("SELECT * FROM Sync WHERE path=:path") abstract suspend fun sync(path: String): Sync?
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun stamp(record: Sync)
    @Query("SELECT * FROM Mark") abstract fun marks(): Flow<List<Mark>>
    @Query("SELECT * FROM Mark WHERE id=:id") abstract suspend fun mark(id: String): Mark?
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun update(mark: Mark)
    @Query("UPDATE Mark SET position=0, watched=0, touched=0") abstract suspend fun clearHistory()
    @Query("SELECT * FROM Video WHERE (words LIKE '% asl' OR words LIKE '% american sign language') AND expires>:now ORDER BY date DESC")
    abstract suspend fun signed(now: Long): List<Video>
    @Query("SELECT * FROM Video WHERE kind=:kind AND expires>:now ORDER BY date DESC LIMIT 80")
    abstract suspend fun latest(kind: String, now: Long): List<Video>
    @Query("""SELECT Video.* FROM Video JOIN Titles ON Video.rowid=Titles.rowid
        WHERE Titles MATCH :query AND expires>:now ORDER BY date DESC""")
    abstract suspend fun find(query: String, now: Long): List<Video>

    @Transaction
    open suspend fun merge(rows: List<Video>, replaceOrder: Boolean) {
        for (chunk in rows.chunked(300)) {
            val old = lookup(chunk.map { it.id }).associateBy { it.id }
            save(chunk.map { fresh ->
                val prev = old[fresh.id] ?: return@map fresh
                val rank = if (replaceOrder) fresh.rank else prev.rank
                if (prev.checked != 0L && prev.expires > now()) prev.copy(rank = rank).withKnownMetadata(fresh)
                else fresh.copy(rank = rank, expires = if (fresh.expires == Long.MAX_VALUE) prev.expires else fresh.expires)
                    .withKnownMetadata(prev)
            })
        }
    }

    @Transaction
    open suspend fun edit(id: String, change: (Mark) -> Mark) = update(change(mark(id) ?: Mark(id)))
}

@Database(entities = [Show::class, Video::class, Titles::class, Mark::class, Sync::class, Membership::class], version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)])
abstract class Library : RoomDatabase() {
    abstract fun dao(): LibraryDao
}
