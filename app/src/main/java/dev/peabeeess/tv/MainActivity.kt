package dev.peabeeess.tv

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.MaterialTheme
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    private val model by viewModels<Catalog>()
    private val updates = Updates(this)
    private var handle: (Int) -> Boolean = { false }
    var lockSettings: () -> Unit = {}
    override fun onStop() {
        lockSettings()
        super.onStop()
    }

    var pauseVideo: () -> Unit = {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updates.check(automatic = true)
        setContent {
            MaterialTheme(colorScheme = androidx.tv.material3.darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Night)) {
                    if (model.prefs != null) Client(model, updates, this@MainActivity) { handle = it }
                }
            }
        }
    }

    // Activity.dispatchKeyEvent is the public Android window callback. Core's override
    // also implements an AndroidX-internal interface, which triggers a false positive.
    @android.annotation.SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount > 0 && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER)) return true
            if (handle(event.keyCode)) return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        model.visible = true
    }
    override fun onPause() {
        model.visible = false
        pauseVideo()
        super.onPause()
    }

    fun stayAwake(active: Boolean) {
        if (active) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

class Prompt(val title: String, val initial: String = "", val pin: Boolean = false,
             val change: (String) -> Unit = {}, val done: (String) -> Unit)

@Composable
private fun Input(prompt: Prompt, close: () -> Unit) {
    Dialog(onDismissRequest = close) {
        var value by remember { mutableStateOf(prompt.initial) }
        val focus = remember { FocusRequester() }
        Column(Modifier.width(430.dp).background(Slate, RoundedCornerShape(20.dp)).padding(24.dp)) {
            Label(prompt.title, 20, bold = true)
            Spacer(Modifier.height(14.dp))
            BasicTextField(value, {
                if (it.length <= 70 && (!prompt.pin || it.length <= 4 && it.all(Char::isDigit))) {
                    value = it
                    prompt.change(it)
                    if (prompt.pin && it.length == 4) {
                        close()
                        prompt.done(it)
                    }
                }
            }, modifier = Modifier.fillMaxWidth().focusRequester(focus).background(Night, RoundedCornerShape(8.dp)).padding(14.dp),
                textStyle = TextStyle(color = Snow, fontSize = 19.sp), cursorBrush = SolidColor(Mint), singleLine = true,
                visualTransformation = if (prompt.pin) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (prompt.pin) KeyboardType.NumberPassword else KeyboardType.Text,
                    imeAction = if (prompt.pin) ImeAction.Done else ImeAction.Search),
                keyboardActions = KeyboardActions(onAny = { close(); prompt.done(value) }))
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
    }
}

@Composable
internal fun EditionPicker(selected: Edition, close: () -> Unit, choose: (Edition) -> Unit) {
    Dialog(onDismissRequest = close) {
        val initial = remember { FocusRequester() }
        var focus by remember { mutableStateOf(selected) }
        Column(Modifier.width(340.dp).background(Night, RoundedCornerShape(20.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Label("American Sign Language", 19, bold = true)
            Label("Applies across this TV", 14, Frost)
            Edition.entries.forEach { edition ->
                val active = edition == selected
                val tile = Tile(edition.title + if (active) "    ✓" else "", chosen = active) {
                    choose(edition)
                    close()
                }
                Pill(tile, focus == edition, setting = true,
                    modifier = (if (active) Modifier.focusRequester(initial) else Modifier)
                        .onFocusChanged { if (it.isFocused) focus = edition })
            }
        }
        val window = LocalWindowInfo.current
        val input = LocalInputModeManager.current
        LaunchedEffect(window) {
            // A TV can still be in touch mode after returning from Android's package installer.
            snapshotFlow { window.isWindowFocused }.first { it }
            input.requestInputMode(InputMode.Keyboard)
            initial.requestFocus()
        }
    }
}

@Composable
internal fun Client(model: Catalog, updates: Updates, activity: MainActivity, keys: ((Int) -> Boolean) -> Unit) {
    val roots = remember {
        Tab.entries.associateWith { Route(it) }.also { it.getValue(Tab.Browse).row = "/0" }
    }
    var stack by remember { mutableStateOf(listOf(roots.getValue(Tab.Home))) }
    val route = stack.last()
    var menu by remember { mutableStateOf<Tab?>(null) }
    var prompt by remember { mutableStateOf<Prompt?>(null) }
    var notice by remember { mutableStateOf("") }
    var playback by remember { mutableStateOf<Pair<Video, Boolean>?>(null) }
    val prefs = model.prefs ?: return
    val rules = prefs.rules
    val queueSettings = prefs.queueSettings
    val marks = model.marks
    val signed = model.signed.filter { it.allowed(rules, now()) }
    val signedShows = signed.map { it.series }.toSet()
    val shows = model.shows.filter { it.id !in rules.hidden && (rules.edition != Edition.Signed || it.id in signedShows) }
    var pickingEdition by remember { mutableStateOf(false) }
    val filtered = rules.edition != Edition.All
    val filter = Tile(if (filtered) "Filters   ·   ${rules.edition.title}" else "Filters", "asl", chosen = filtered) {
        pickingEdition = true
    }
    val saved = model.saved.filter { it.allowed(rules, now()) }
    fun open(page: Route) { stack = stack + page; menu = null; notice = "" }
    fun select(tab: Tab) {
        fun go() { menu = null; notice = ""; stack = listOf(roots.getValue(tab)) }
        val pin = prefs[Options.pin]
        if (tab == Tab.Settings && pin != null) {
            prompt = Prompt("Settings PIN", pin = true) { if (checkPin(it, pin)) go() else notice = "Incorrect PIN" }
        } else go()
    }
    SideEffect {
        activity.lockSettings = {
            if (route.tab == Tab.Settings && model.prefs?.get(Options.pin) != null) {
                prompt = null
                select(Tab.Home)
            }
        }
    }
    LaunchedEffect(route, route.row, route.filter) {
        if (route.tab == Tab.Settings && route.filter == "clear") {
            if (route.row == "history") delay(5000)
            route.filter = ""
        }
    }
    fun play(video: Video, restart: Boolean = false) {
        menu = null
        notice = ""
        playback = video to restart
        model.playing = true
    }
    fun details(video: Video) = open(Route(route.tab, video = video))
    fun showTile(show: Show) = Tile(show.title, show.id, show, mark = marks["show/${show.id}"]) {
        open(Route(route.tab, show = show))
    }
    fun videoTile(video: Video, direct: Boolean = false) = Tile(video.title, video.id, video = video, mark = marks[video.id]) {
        if (direct) play(video) else details(video)
    }
    if (playback != null) {
        val (video, restart) = playback!!
        Player(model, video, restart, activity, keys) {
            playback = null
            model.playing = false
            notice = it
        }
        return
    }

    BackHandler(menu != null || stack.size > 1 || route.tab != Tab.Home || route.row.isNotBlank()) {
        when {
            menu != null -> menu = null
            stack.size > 1 -> { stack = stack.dropLast(1); notice = "" }
            route.tab != Tab.Home -> select(Tab.Home)
            else -> { route.row = ""; route.column = "" }
        }
    }
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(5000); notice = "" } }
    val rows = mutableListOf<Strip>()
    fun shelf(name: String, tiles: List<Tile>) { if (tiles.isNotEmpty()) rows += Strip(name, tiles, name) }
    fun grid(name: String, tiles: List<Tile>) {
        tiles.chunked(4).forEachIndexed { i, line -> rows += Strip("$name/$i", line, if (i == 0) name else "", grid = true) }
    }
    fun retry(label: String, action: () -> Unit) { rows += Strip("retry", listOf(Tile("Retry", action = action)), label) }
    fun recent(items: List<Video>) = items.filter { it.allowed(rules, now()) }
    val resume = saved.filter { (marks[it.id]?.position ?: 0) > 0 }
    val favorites = shows.filter { marks["show/${it.id}"]?.favorite == true }
    var title = route.tab.title
    var status = model.warning.ifEmpty { model.progress }

    when {
        route.show != null -> {
            val show = shows.firstOrNull { it.id == route.show.id } ?: route.show
            val key = "show/${show.id}"
            var data by remember(route) { mutableStateOf(emptyList<Video>()) }
            var retry by remember(route) { mutableIntStateOf(0) }
            var failed by remember(route) { mutableStateOf(false) }
            var loading by remember(route) { mutableStateOf(true) }
            LaunchedEffect(route, retry) {
                loading = true
                failed = false
                data = model.dao.pageVideos(show.id)
                try {
                    model.load(show, retry > 0)
                    data = model.dao.pageVideos(show.id)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    failed = true
                }
                loading = false
                val missing = data.filter { it.path.startsWith("/videos/") && it.series == show.id && it.episode && !it.numbered && now() - it.checked > 86_400_000L }
                for (entry in missing) {
                    if (!model.visible) break
                    delay(1200)
                    try {
                        model.details(entry)
                        data = model.dao.pageVideos(show.id)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        break
                    }
                }
            }
            status = if (loading) "Loading episodes…" else ""
            title = "Show details"
            val all = recent(data).distinctListings()
            val mixed = all.any { it.series != show.id }
            val episodes = all.filter { it.episode }.let { if (mixed) it else ordered(it, queueSettings.order) }
            val start = resume.firstOrNull { it.series == show.id && it.episode } ?: episodes.firstOrNull() ?: all.firstOrNull()
            val count = if (episodes.isEmpty()) "${all.size} videos" else "${episodes.size} full episodes"
            val buttons = buildList {
                if (start != null) add(Tile(if (start in resume) "▶  Resume" else "▶  Play", "play") { play(start) })
                add(Tile(if (marks[key]?.favorite == true) "♥  Saved" else "♡  Favorite", "fav") { model.favorite(key) })
            }
            rows += Strip("show", buttons, hero = Hero(count, show.title, show.description, "", show))
            if (failed) retry("Couldn’t refresh this show") { retry++ }
            val groups = linkedMapOf<String, List<Video>>()
            if (episodes.isNotEmpty()) groups["Episodes"] = episodes
            all.filterNot { it.episode }.groupBy { when(it.kind) {
                "movie" -> "Movies"; "short" -> "Shorts"; "music" -> "Music"
                "podcast" -> "Podcasts"; else -> "Clips"
            } }.forEach { (type, list) -> groups[type] = list }
            val filterIndex = groups.size
            if (!mixed) episodes.filter { it.numbered }.groupBy { it.season }.toSortedMap().forEach { (s, v) -> groups["Season $s"] = v }
            val name = route.filter.takeIf { it in groups } ?: groups.keys.firstOrNull()
            val tabs = groups.keys.map { group -> Tile(group, chosen = group == name) { route.filter = group } }
            rows += Strip("groups", tabs.take(filterIndex) + filter + tabs.drop(filterIndex))
            if (groups.isNotEmpty()) {
                grid("", groups[name].orEmpty().map { videoTile(it) })
            } else if (!loading && !failed) status = "No matching videos available"
        }
        route.video != null -> {
            var video by remember(route) { mutableStateOf(route.video) }
            var info by remember(route) { mutableStateOf("") }
            LaunchedEffect(route) {
                try { video = model.details(video).video }
                catch (e: Exception) {
                    if (e is CancellationException) throw e
                    info = "Couldn’t refresh details"
                }
            }
            val v = video
            val mark = marks[v.id]
            val hasResume = (mark?.position ?: 0) > 0
            title = "Video details"
            status = info
            if (v.allowed(rules, now())) {
                var related by remember(route) { mutableStateOf(emptyList<Video>()) }
                LaunchedEffect(route, v.series, model.revision) { if (v.series.isNotEmpty()) related = model.dao.series(v.series).distinctListings(v.id) }
                val buttons = buildList {
                    add(Tile(if (hasResume) "▶  Resume" else "▶  Play", "play") { play(v) })
                    if (hasResume) add(Tile("Start over") { play(v, true) })
                    add(Tile(if (mark?.favorite == true) "♥  Saved" else "♡  Favorite", "fav") { model.favorite(v.id) })
                }
                rows += Strip("episode", buttons, hero = Hero("${v.show}    ${v.label}${v.time}", v.title, v.summary, v.art))
                val actions = buildList {
                    alternate(v, related, rules, now())?.let { other ->
                        add(Tile(if (other.signed) "View ASL version" else "View standard version") {
                            stack = stack.dropLast(1) + Route(route.tab, video = other)
                        })
                    }
                    shows.find { it.id == v.series }?.let { show -> add(Tile("View show") { open(Route(route.tab, show = show)) }) }
                    add(Tile(if (mark?.watched == true) "Mark unwatched" else "Mark watched", "watched") {
                        model.edit(v.id) { it.copy(position = 0, watched = !it.watched, touched = if (it.watched) 0 else now()) }
                    })
                }
                rows += Strip("actions", actions)
                shelf("More from ${v.show}", recent(related).filter { it.id != v.id && it.kind == v.kind }.map { videoTile(it) })
            } else rows += Strip("unavailable", listOf(Tile("Go back") { stack = stack.dropLast(1) }), "This video is no longer available")
        }
        route.tab == Tab.Home -> {
            title = "PeaBeeEss Kids"
            val new = if (rules.edition == Edition.Signed) signed.filter { it.episode } else recent(model.recent)
            val first = recent(model.featured).firstOrNull() ?: new.firstOrNull()
            if (first != null) {
                val actions = buildList {
                    add(Tile("▶  Play now") { play(first) })
                    add(Tile("Details") { details(first) })
                    if (filtered) add(filter)
                }
                rows += Strip("featured", actions, hero = Hero("FEATURED    /    ${first.show}" +
                    if (first.signed) "   ·   ASL" else "", first.title, first.summary, first.art))
            } else if (filtered) rows += Strip("versions", listOf(filter))
            shelf("Continue Watching", resume.map { videoTile(it, true) })
            var next by remember { mutableStateOf(emptyList<Video>()) }
            LaunchedEffect(saved, rules, queueSettings) {
                next = saved.filter { it.episode && marks[it.id]?.watched == true }.distinctBy { it.series }.mapNotNull { v ->
                    playlist(model.dao.series(v.series), v, rules, now(), queueSettings).drop(1)
                        .firstOrNull { marks[it.id]?.watched != true && it !in resume }
                }
            }
            shelf("Next Up", recent(next).map { videoTile(it, true) })
            shelf("Favorite Shows", favorites.map(::showTile))
            shelf("All Shows", shows.map(::showTile))
            shelf("Recently Added", new.take(24).map { videoTile(it) })
            shelf("Movies", (if (rules.edition == Edition.Signed) signed.filter { it.kind == "movie" } else recent(model.movies)).take(20).map { videoTile(it) })
            if (rules.edition != Edition.Standard) shelf("American Sign Language", signed.take(30).map { videoTile(it) })
            if (rows.all { it.name == "versions" } && model.progress.isEmpty()) {
                retry(if (rules.edition == Edition.Signed) "No signed videos loaded yet" else "Couldn’t load the catalog") { model.refresh(true) }
            }
        }
        route.tab == Tab.Browse -> {
            title = "All Shows   ·   ${shows.size}"
            val letters = shows.map { it.title.take(1).uppercase() }.distinct()
            rows += Strip("letters", listOf(filter) + letters.map { letter -> Tile(letter) {
                val index = shows.indexOfFirst { it.title.startsWith(letter, true) }
                route.row = "/${index / 4}"
                route.column = shows[index].id
            } })
            grid("", shows.map(::showTile))
        }
        route.tab == Tab.Search -> {
            var results by remember(route) { mutableStateOf(route.matches) }
            var searching by remember(route) { mutableStateOf(true) }
            val query = route.query
            val words = normalized(query)
            LaunchedEffect(query, model.revision, rules) {
                searching = true
                delay(180)
                results = model.results(query)
                route.matches = results
                searching = false
            }
            rows += Strip("search", listOf(Tile(if (query.isBlank()) "Search shows and videos…" else "Search   ·   $query", "input") {
                prompt = Prompt("Search shows and videos", query, change = { route.query = it }) { route.query = it }
            }, Tile("Clear") { route.query = "" }, filter))
            val matches = shows.filter { normalized(it.title).contains(words) }
            if (matches.isNotEmpty()) shelf(if (words.isEmpty()) "All Shows" else "Shows", matches.map(::showTile))
            if (words.isEmpty() && rules.edition == Edition.Signed) grid("American Sign Language", signed.map { videoTile(it) })
            if (words.isNotEmpty()) {
                grid("Episodes", recent(results).filter { it.episode }.map { videoTile(it) })
                grid("Podcasts", recent(results).filter { it.kind == "podcast" }.map { videoTile(it) })
                grid("Movies & other videos", recent(results).filterNot { it.episode || it.kind == "podcast" }.map { videoTile(it) })
                if (results.isEmpty() && matches.isEmpty()) rows += Strip("empty", listOf(Tile("Clear search") { route.query = "" }),
                    if (searching) "Looking for titles…" else if (status.isEmpty()) "No matches" else "No matches in indexed titles yet")
            }
        }
        route.tab == Tab.Library -> {
            status = "Saved on this TV   ·   ${rules.edition.title}"
            shelf("Continue Watching", resume.map { videoTile(it, true) })
            shelf("Favorite Shows", favorites.map(::showTile))
            shelf("Favorite Videos", saved.filter { marks[it.id]?.favorite == true }.map { videoTile(it) })
            grid("History", saved.filter { (marks[it.id]?.touched ?: 0) > 0 }.map { videoTile(it) })
            if (rows.isEmpty()) rows += Strip("empty", listOf(Tile("Browse shows") { select(Tab.Browse) }), "Watch or favorite something to see it here")
        }
        else -> {
            title = if (route.hidden) "Hide shows" else "Settings"
            status = "v${BuildConfig.VERSION_NAME}"
            rows += settings(route, model, updates, { open(Route(Tab.Settings, hidden = true)) }, { prompt = it }, { notice = it })
            if (BuildConfig.DEBUG && !route.hidden) rows.add(Strip("test", listOf(Tile("Offline playback test") { play(demoVideos().first()) }), "Diagnostics", setting = true))
        }
    }
    key(route) { TvLayout(route, rows, title, notice.ifEmpty { status }, menu, ::select, { menu = it }, keys) }
    if (pickingEdition) EditionPicker(rules.edition, { pickingEdition = false }) { edition ->
        model.change { it[Options.edition] = edition.name }
    }
    prompt?.let { key(it) { Input(it) { prompt = null } } }
}
