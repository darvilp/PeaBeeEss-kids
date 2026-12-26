package dev.peabeeess.tv

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

private val Context.store by preferencesDataStore("family")

object Options {
    val edition = stringPreferencesKey("edition")
    val autoplay = booleanPreferencesKey("auto")
    val loop = booleanPreferencesKey("loop")
    val pbsOrder = booleanPreferencesKey("pbsOrder")
    val limit = intPreferencesKey("limit")
    val full = booleanPreferencesKey("full")
    val hidden = stringSetPreferencesKey("hidden")
    val pin = stringPreferencesKey("pin")
    val audio = stringPreferencesKey("audio")
    val cc = stringPreferencesKey("cc")
}

val Preferences.rules get() = Rules(this[Options.full] == true, this[Options.hidden].orEmpty(),
    Edition.entries.firstOrNull { it.name == this[Options.edition] } ?: Edition.All)
val Preferences.queueSettings get() = QueueSettings(
    loop = this[Options.loop] != false,
    order = if (this[Options.pbsOrder] == true) EpisodeOrder.Pbs else EpisodeOrder.Season,
    limit = this[Options.limit] ?: 0
)

fun now() = System.currentTimeMillis()
private const val HOME = "catalog:home"
private const val SITEMAP = "/sitemap.xml"
private const val PROGRAM_VERSION = "metadata-1"

class Catalog(app: Application) : AndroidViewModel(app) {
    private val db = Room.databaseBuilder(app, Library::class.java, "library.db").build()
    val dao = db.dao()
    private val store = app.store
    private val pacer = CatalogPacer()
    private val graph = PbsGraph(beforeRequest = pacer::awaitTurn)
    var prefs by mutableStateOf<Preferences?>(null)
        private set
    val rules get() = prefs?.rules ?: Rules()
    var shows by mutableStateOf(emptyList<Show>())
    var marks by mutableStateOf(emptyMap<String, Mark>())
    var saved by mutableStateOf(emptyList<Video>())
    var recent by mutableStateOf(emptyList<Video>())
    var signed by mutableStateOf(emptyList<Video>())
    var movies by mutableStateOf(emptyList<Video>())
    var featured by mutableStateOf(emptyList<Video>())
    var progress by mutableStateOf("Loading shows…")
    var warning by mutableStateOf("")
    var revision by mutableIntStateOf(0)
    var playing by mutableStateOf(false)
    var visible = true
    private val locks = ConcurrentHashMap<String, Mutex>()
    private var worker: Job? = null
    @Volatile private var waitUntil = 0L

    init {
        viewModelScope.launch { store.data.collect { prefs = it } }
        viewModelScope.launch { dao.shows().collect { shows = it } }
        viewModelScope.launch {
            dao.marks().collectLatest { data ->
                marks = data.associateBy { it.id }
                saved = data.filter { it.favorite || it.touched > 0 }.map { it.id }.chunked(400)
                    .flatMap { dao.lookup(it) }.sortedByDescending { marks[it.id]?.touched }
            }
        }
        refresh()
    }

    fun change(edit: (MutablePreferences) -> Unit) {
        viewModelScope.launch { store.edit { edit(it) } }
    }

    fun edit(id: String, change: (Mark) -> Mark) {
        viewModelScope.launch { dao.edit(id, change) }
    }

    fun cycleEdition() = change { it[Options.edition] = it.rules.edition.next().name }

    fun favorite(id: String) = edit(id) { it.copy(favorite = !it.favorite) }
    fun history() { viewModelScope.launch { dao.clearHistory() } }

    suspend fun results(query: String): List<Video> {
        val words = searchQuery(query)
        if (words.isBlank()) return emptyList()
        val policy = rules
        val prefix = normalized(query)
        return withContext(Dispatchers.IO) {
            dao.find(words, now()).filter { it.allowed(policy, now()) }.distinctListings()
                .sortedBy { if (it.words.startsWith(prefix)) 0 else 1 }
        }
    }

    private suspend fun shelves() {
        signed = dao.signed(now()).distinctListings()
        recent = dao.latest("fullEpisode", now()).distinctListings()
        movies = dao.latest("movie", now()).distinctListings()
        revision++
    }

    private suspend fun fetch(path: String, tag: String = "", playback: Boolean = false) = withContext(Dispatchers.IO) {
        if (!playback) pacer.awaitTurn()
        if (waitUntil > now()) throw SlowDown(1)
        try {
            PbsCatalogSource.get(path, tag)
        } catch (e: SlowDown) {
            waitUntil = now() + e.waitSeconds.coerceIn(60L, 86400L) * 1000
            throw e
        }
    }

    private suspend fun <T> optional(request: suspend () -> T): T? = try {
        request()
    } catch (e: Exception) {
        if (e is CancellationException || e is SlowDown) throw e
        null
    }

    private fun Sync?.currentProgram() =
        this != null && freshAt(now()) && (tag == PROGRAM_VERSION || !graph.available)

    private suspend fun saveProgram(show: Show, entries: List<Video>, fromCache: Boolean = false) {
        val rows = withContext(Dispatchers.IO) { graph.enrich(show, entries) }
        val changed = if (fromCache) rows.filterIndexed { i, row -> row != entries[i] } else rows
        if (changed.isEmpty()) return
        dao.merge(changed, true)
        // A favorite or unfinished video may have been classified more precisely.
        val byId = changed.associateBy { it.id }
        saved = saved.map { byId[it.id]?.withKnownMetadata(it) ?: it }
    }

    // The API owns program order. Match the website's richer metadata by legacy media ID.
    suspend fun load(show: Show, force: Boolean = false) {
        locks.getOrPut(show.id) { Mutex() }.withLock {
            val old = dao.sync(show.key)
            if (!force && old.currentProgram()) return
            if (!force && old != null && old.freshAt(now())) {
                // Upgrade the v1.0 cache without downloading all the program pages again.
                saveProgram(show, dao.series(show.id), fromCache = true)
                if (graph.available) dao.stamp(old.copy(tag = PROGRAM_VERSION))
                return
            }
            val all = shows.ifEmpty { dao.all() }
            val api = if (show.api.isBlank()) null else optional {
                val page = fetch(show.api)
                withContext(Dispatchers.Default) { KidsApi.parse(page.text!!, show.api, all, now()) }
            }
            val web = if (show.path.startsWith("/videos/")) optional {
                val page = fetch(show.path)
                withContext(Dispatchers.Default) { PbsCatalogSource.listing(page.text!!) }
            } else null
            val originals = web?.videos.orEmpty()
            val apiRows = api?.videos.orEmpty().map { it.video }
            if (apiRows.isEmpty() && originals.isEmpty()) throw IOException("No listings")
            val known = dao.series(show.id).filter { it.path.startsWith("/videos/") }
            val matching = (originals + known).distinctBy { it.id }.filter { it.series == show.id }
            val entries = KidsApi.combine(apiRows.filter { it.series == show.id }, matching)
            if (entries.isEmpty()) dao.collection(show.id, originals.ifEmpty { apiRows })
            else saveProgram(show, entries)
            val description = api?.description.orEmpty().ifBlank { web?.description.orEmpty() }
            if (description.isNotBlank()) dao.saveShows(listOf(show.copy(description = description)))
            dao.stamp(Sync(show.key, now(), if (graph.available) PROGRAM_VERSION else ""))
        }
    }

    suspend fun details(video: Video, fresh: Boolean = false): Resolved {
        val stored = dao.video(video.id) ?: video
        if (!fresh && video.path.startsWith("/v2/")) return Resolved(stored, null)
        if (video.series == "demo") return Resolved(video, null)
        if (!fresh && now() - stored.checked < DAY) return Resolved(stored, null)
        val resolved = try {
            val page = fetch(video.path, playback = fresh)
            if (video.path.startsWith("/v2/")) {
                val all = shows
                val listing = withContext(Dispatchers.Default) { KidsApi.parse(page.text!!, video.path, all, now()) }
                listing.videos.find { it.video.mediaId == video.mediaId } ?: throw Unavailable()
            } else withContext(Dispatchers.Default) { PlaybackResolver.parse(page.text!!, video, now()) }
        } catch (_: Unavailable) {
            Resolved(video.copy(expires = now(), checked = now()), null)
        }
        // The detail response may come from a different collection (e.g. Featured).
        val current = resolved.video.withKnownMetadata(stored).copy(rank = stored.rank)
        dao.save(listOf(current))
        return resolved.copy(video = current)
    }

    private suspend fun awaitIdle() {
        while (!visible || playing) delay(1500)
        currentCoroutineContext().ensureActive()
    }

    private suspend fun home(force: Boolean): List<Show> {
        val previous = dao.all()
        featured = dao.members(HOME)
        if (!force && previous.isNotEmpty() && dao.sync(HOME).freshAt(now(), HOME_TTL)) return previous
        val programs = optional { fetch(KidsApi.home).text }
        val web = optional {
            val page = fetch("/videos")
            withContext(Dispatchers.Default) { PbsCatalogSource.listing(page.text!!) }
        }
        val indexed = programs?.let { body ->
            optional { withContext(Dispatchers.Default) { KidsApi.shows(body, web?.shows ?: previous) } }
        }
        val list = (indexed ?: web?.shows ?: throw IOException("No catalog")).map { show ->
            val prev = previous.find { it.id == show.id }
            show.copy(description = prev?.description.orEmpty(), api = show.api.ifEmpty { prev?.api.orEmpty() })
        }
        require(list.isNotEmpty())
        dao.saveShows(list)
        if (indexed != null && web != null) dao.prune(list.map { it.id })
        if (web != null) {
            dao.merge(web.videos, false)
            featured = web.videos.filter { it.episode }.distinctBy { it.id }
            dao.collection(HOME, featured)
        }
        if (indexed != null && web != null) dao.stamp(Sync(HOME, now(), ""))
        return list
    }

    fun refresh(force: Boolean = false) {
        worker?.cancel()
        worker = viewModelScope.launch {
            warning = ""
            progress = "Loading shows…"
            shelves()
            try {
                val list = home(force)
                shelves()
                var missed = 0
                // Load signed editions up front, including entries omitted on some series pages.
                try {
                    val path = "/videos/american-sign-language-full-episodes"
                    val old = dao.sync(path)
                    if (force || !old.freshAt(now())) {
                        val response = fetch(path, old?.tag.orEmpty())
                        response.text?.let { html ->
                            val items = withContext(Dispatchers.Default) { PbsCatalogSource.listing(html).videos }
                            dao.merge(items.filter { it.signed }, false)
                        }
                        dao.stamp(Sync(path, now(), response.tag))
                        shelves()
                    }
                } catch (e: Exception) {
                    if (e is CancellationException || e is SlowDown) throw e
                    warning = "ASL collection needs a refresh"
                }
                list.forEachIndexed { i, show ->
                    awaitIdle()
                    progress = "Indexing shows   ${i + 1} / ${list.size}"
                    try {
                        val old = dao.sync(show.key)
                        if (force || !old.currentProgram()) {
                            load(show, force)
                        }
                    } catch (e: Exception) {
                        if (e is CancellationException || e is SlowDown) throw e
                        missed++
                    }
                    if (i % 6 == 0) shelves()
                }
                shelves()
                if (missed > 0) warning = "$missed shows need a refresh"
                indexGaps(force)
                progress = ""
                shelves()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                warning = if (e is SlowDown) "PBS is busy. Try again later." else "Partial catalog  ·  Refresh in Settings"
                progress = ""
            }
        }
    }

    private suspend fun indexGaps(force: Boolean) {
        if (!force && dao.sync(SITEMAP).freshAt(now())) return
        awaitIdle()
        val index = fetch(SITEMAP)
        val pages = withContext(Dispatchers.Default) { PbsCatalogSource.sitemapPages(index.text!!) }
        pages.forEachIndexed { i, path ->
            awaitIdle()
            val old = dao.sync(path)
            if (force || !old.freshAt(now())) {
                progress = "Indexing videos   ${i + 1} / ${pages.size}"
                val response = fetch(path, old?.tag.orEmpty())
                response.text?.let { xml ->
                    val items = withContext(Dispatchers.Default) { PbsCatalogSource.sitemap(xml) }
                    dao.gaps(items.filter { it.expires > now() })
                }
                dao.stamp(Sync(path, now(), response.tag))
                if (i % 10 == 0) { signed = dao.signed(now()).distinctListings(); revision++ }
            }
        }
        // Only stamp a complete pass. Resume interrupted indexing on next launch.
        if (pages.isNotEmpty()) dao.stamp(Sync(SITEMAP, now(), ""))
    }
}
