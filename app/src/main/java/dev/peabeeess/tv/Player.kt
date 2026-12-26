package dev.peabeeess.tv

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import kotlinx.coroutines.*
import java.util.Locale

private fun clock(ms: Long) = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Player(model: Catalog, video: Video, restart: Boolean, activity: MainActivity,
           keys: ((Int) -> Boolean) -> Unit, exit: (String) -> Unit) {
    val prefs = model.prefs!!
    var queue by remember { mutableStateOf<EpisodeQueue?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var controls by remember { mutableStateOf(true) }
    var focus by remember { mutableIntStateOf(0) }
    var input by remember { mutableIntStateOf(0) }
    var scrub by remember { mutableStateOf<Long?>(null) }
    val current = queue?.current ?: video
    val played = queue?.played ?: 0
    val next = queue?.next
    val player = remember { ExoPlayer.Builder(activity).build().also { it.setHandleAudioBecomingNoisy(true) } }
    val demo = current.series == "demo"
    val cc = prefs[Options.cc] ?: "English"
    val audio = prefs[Options.audio] ?: "English"
    fun save() {
        val ms = player.currentPosition
        val id = player.currentMediaItem?.mediaId ?: return
        if (!demo && ms > 0 && player.playbackState != androidx.media3.common.Player.STATE_ENDED) {
            model.edit(id) { it.copy(position = ms, watched = false, touched = now()) }
        }
    }
    fun pause() {
        paused = true
        player.pause()
        countdown = 0
        controls = true
        save()
    }
    fun step() {
        val following = queue?.advance() ?: return
        save()
        scrub = null
        player.stop()
        player.clearMediaItems()
        countdown = 0
        paused = false
        position = 0
        duration = 0
        busy = true
        message = ""
        focus = 0
        controls = true
        queue = following
        attempt = 0
    }

    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                val id = queue?.current?.id ?: return
                if (player.currentMediaItem?.mediaId != id) return
                when (state) {
                    androidx.media3.common.Player.STATE_IDLE -> Unit
                    androidx.media3.common.Player.STATE_BUFFERING -> busy = true
                    androidx.media3.common.Player.STATE_READY -> {
                        busy = false
                        duration = player.duration.coerceAtLeast(0)
                    }
                    androidx.media3.common.Player.STATE_ENDED -> {
                        if (!demo) model.edit(id) { it.copy(position = 0, watched = true, touched = now()) }
                        if (model.prefs?.get(Options.autoplay) != false && queue?.next != null && model.visible) {
                            focus = 0
                            countdown = 5
                        } else exit("Finished")
                    }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                save()
                busy = false
                message = "Playback stopped. Check your connection or choose another video."
                focus = 0
            }
        }
        player.addListener(listener)
        activity.pauseVideo = { if (countdown > 0) exit("") else pause() }
        onDispose {
            save()
            activity.pauseVideo = {}
            activity.stayAwake(false)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(cc, audio) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(if (audio == "Spanish") "es" else "en")
            .setPreferredAudioRoleFlags(if (audio == "Audio description") C.ROLE_FLAG_DESCRIBES_VIDEO else 0)
            .setPreferredTextLanguage(if (cc == "Spanish") "es" else "en")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, cc == "Off")
            .build()
    }
    LaunchedEffect(played, current.id, attempt) {
        busy = true
        message = ""
        try {
            val resolved = if (demo) Resolved(current, null) else model.details(current, fresh = true)
            val item = resolved.video
            if ((!demo && !item.allowed(model.rules, now())) || (!demo && resolved.stream == null) ||
                (played > 0 && (item.series != current.series || item.signed != current.signed || !item.episode))) {
                if (played == 0) {
                    busy = false
                    focus = 0
                    message = "This video isn’t available on PBS KIDS right now."
                } else {
                    val following = queue?.skipUnavailable()
                    if (following == null) exit("Video unavailable") else queue = following
                }
                return@LaunchedEffect
            }
            if (queue == null) {
                val show = model.shows.find { it.id == item.series }
                if (show != null && item.episode && model.dao.sync(show.key) == null) {
                    try { model.load(show) } catch (e: Exception) { if (e is CancellationException) throw e }
                }
                val list = if (demo) demoVideos() else model.dao.series(item.series)
                val settings = prefs.queueSettings
                val items = playlist(list, item, if (demo) Rules() else model.rules, now(), settings)
                if (items.isEmpty()) {
                    exit("Video unavailable")
                    return@LaunchedEffect
                }
                queue = EpisodeQueue(items, settings)
            }
            val startOver = attempt == 0 && ((played == 0 && restart) || queue?.repeating == true)
            val resume = if (demo || startOver) 0L else model.dao.mark(item.id)?.position ?: 0L
            player.setMediaItem(resolved.media(), resume)
            player.prepare()
            player.playWhenReady = !paused && model.visible
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            message = "Can’t load this video. Check your connection and try again."
            busy = false
            focus = 0
        }
    }
    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            if (countdown == 1) step() else if (countdown > 1) countdown--
        }
    }
    LaunchedEffect(played, input, paused, busy, message, controls) {
        activity.stayAwake(!paused && message.isEmpty())
        if (controls && !paused && !busy && message.isEmpty()) {
            delay(4500)
            controls = false
            focus = 0
        }
    }
    LaunchedEffect(played) {
        var ticks = 0
        while (true) {
            if (controls) position = player.currentPosition
            if (++ticks % 20 == 0 && player.isPlaying) save()
            delay(500)
        }
    }
    fun toggle() {
        if (paused) { paused = false; player.play() } else pause()
    }
    fun seek(ms: Long) {
        val end = (player.duration - 500).coerceAtLeast(0)
        if (end > 0) player.seekTo((player.currentPosition + ms).coerceIn(0, end))
    }
    fun scrubBy(ms: Long) {
        if (duration > 0) scrub = ((scrub ?: player.currentPosition) + ms).coerceIn(0L, (duration - 900).coerceAtLeast(0))
    }
    LaunchedEffect(scrub, input) {
        val target = scrub ?: return@LaunchedEffect
        delay(800)
        player.seekTo(target)
        position = target
        scrub = null
    }
    val buttons = buildList {
        if (countdown > 0) {
            add(Tile("Cancel") { exit("") })
            add(Tile("Play now") { step() })
        } else if (message.isNotEmpty()) {
            add(Tile("Retry") { attempt++ })
            add(Tile("Go back") { exit("") })
        } else {
            add(Tile(if (paused) "Play" else "Pause") { toggle() })
            add(Tile("− 10s") { seek(-10000) })
            add(Tile("+ 30s") { seek(30000) })
            add(Tile("CC · $cc") { model.change { it[Options.cc] = nextChoice(cc, ccChoices) } })
            add(Tile("Audio · $audio") { model.change { it[Options.audio] = nextChoice(audio, audioChoices) } })
            if (next != null) add(Tile("Next") { step() })
            add(Tile("Stop") { exit("") })
        }
    }
    BackHandler { exit("") }
    SideEffect {
        keys { key ->
            val hidden = !controls && countdown == 0 && message.isEmpty()
            input++
            controls = true
            when (key) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (focus == -1) focus = 0 else buttons.getOrNull(focus)?.action?.invoke()
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (countdown == 0) toggle()
                KeyEvent.KEYCODE_MEDIA_PAUSE -> if (countdown == 0) pause()
                KeyEvent.KEYCODE_MEDIA_PLAY -> if (paused) toggle()
                KeyEvent.KEYCODE_MEDIA_STOP -> exit("")
                KeyEvent.KEYCODE_MEDIA_NEXT -> step()
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> scrubBy(60000)
                KeyEvent.KEYCODE_MEDIA_REWIND -> scrubBy(-60000)
                KeyEvent.KEYCODE_DPAD_UP -> if (message.isEmpty() && countdown == 0) focus = -1
                KeyEvent.KEYCODE_DPAD_DOWN -> focus = 0
                KeyEvent.KEYCODE_DPAD_LEFT -> if (focus == -1) scrubBy(-60000) else if (hidden) seek(-10000) else focus = (focus - 1).coerceAtLeast(0)
                KeyEvent.KEYCODE_DPAD_RIGHT -> if (focus == -1) scrubBy(60000) else if (hidden) seek(30000) else focus = (focus + 1).coerceAtMost(buttons.lastIndex)
                else -> return@keys false
            }
            true
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(modifier = Modifier.fillMaxSize().then(if (current.signed && controls) Modifier.padding(bottom = 110.dp) else Modifier), factory = { context ->
            PlayerView(context).also {
                it.useController = false
                it.isFocusable = false
                it.player = player
            }
        }, update = { it.subtitleView?.setPadding(0, 0, 0, if (controls) (110 * it.resources.displayMetrics.density).toInt() else 0) })
        if (countdown > 0 && next != null) {
            Column(Modifier.align(Alignment.BottomEnd).padding(34.dp).width(342.dp)
                .background(Night.copy(.97f), RoundedCornerShape(18.dp)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Label("UP NEXT IN $countdown", 14, Mint, true)
                if (next.art.isNotEmpty()) AsyncImage(next.art, null, Modifier.fillMaxWidth().height(144.dp)
                    .clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
                Label(next.title, 21, bold = true, lines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    buttons.forEachIndexed { i, tile -> Pill(tile, focus == i) }
                }
            }
        } else if (controls || message.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Night, Color.Transparent)))
                .padding(32.dp)) {
                Label("${current.show}    ·    ${current.label}", 15, Mint, true)
                Label(current.title, 24, bold = true)
            }
            if (busy) Label("Loading…", 19, mod = Modifier.align(Alignment.Center))
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Night, Night)))
                .padding(horizontal = 34.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message.isNotEmpty()) Label(message, 19, Accent)
                else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Label(clock(scrub ?: position), color = if (focus == -1) Mint else Snow)
                    Box(Modifier.weight(1f).height(if (focus == -1) 12.dp else 6.dp).background(Slate)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(((scrub ?: position).toFloat() / (if (duration > 0) duration else Long.MAX_VALUE))
                            .coerceIn(0f, 1f)).background(Mint))
                    }
                    Label("−" + clock((duration - (scrub ?: position)).coerceAtLeast(0)))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    buttons.forEachIndexed { i, tile -> Pill(tile, focus == i) }
                }
            }
        }
    }
}
