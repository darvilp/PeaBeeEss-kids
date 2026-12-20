package dev.peabeeess.tv

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

private fun Episode.mediaItem(): MediaItem {
    hlsUrl?.let { url ->
        // Media3 follows HTTPS redirects and discovers the HLS subtitle groups.
        return MediaItem.Builder().setMediaId(id).setUri(url)
            .setMimeType(MimeTypes.APPLICATION_M3U8).build()
    }
    val base = "asset:///$id/"
    val captions = MediaItem.SubtitleConfiguration.Builder(Uri.parse(base + "en.vtt"))
        .setMimeType(MimeTypes.TEXT_VTT)
        .setLanguage("en")
        .build()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(base + "index.m3u8")
        .setMimeType(MimeTypes.APPLICATION_M3U8)
        .setSubtitleConfigurations(listOf(captions))
        .build()
}

@UnstableApi
class MainActivity : ComponentActivity() {
    private val updates = Updates(this)
    private var library = catalog
    private var queue by mutableStateOf<Queue?>(null)
    private var selected by mutableStateOf(catalog.first())
    private var autoplay by mutableStateOf(true)
    private var captions by mutableStateOf(true)
    private var notice by mutableStateOf("")
    private val positions = mutableStateMapOf<String, Long>()
    private var activePlayer: ExoPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sample = filesDir.resolve("playback.tsv")
        if (BuildConfig.DEBUG && sample.isFile) {
            runCatching { playbackSample(sample.readLines(), System.currentTimeMillis()) }
                .onSuccess {
                    library = it
                    selected = it.first()
                }
                .onFailure { notice = "Invalid or expired sample. Showing local demos." }
        }
        updates.check(automatic = true)
        setContent {
            MaterialTheme(colorScheme = androidx.tv.material3.darkColorScheme()) {
                Box(Modifier.fillMaxSize().background(Color(0xff10182b)).padding(32.dp)) {
                    val session = queue
                    if (session == null) {
                        Browse()
                    } else {
                        BackHandler { stop() }
                        key(session) { Watch(session) }
                    }
                }
            }
        }
    }

    override fun onPause() {
        stop()
        super.onPause()
    }

    private fun stop(message: String = "") {
        activePlayer?.pause()
        queue = null
        notice = message
    }

    @Composable
    private fun Browse() {
        val focus = remember { FocusRequester() }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(library.first().show, color = Color.White, style = MaterialTheme.typography.headlineLarge)
            val available = episodes(library, library.first().show, System.currentTimeMillis())
            val focused = selected.takeIf { it in available } ?: available.firstOrNull()
            if (available.isEmpty()) Text("Episodes expired", color = Color.White)
            for (episode in available) {
                val action = if ((positions[episode.id] ?: 0L) > 0) "Resume" else "Play"
                Button(
                    modifier = if (episode == focused) Modifier.focusRequester(focus) else Modifier,
                    onClick = {
                        selected = episode
                        queue = Queue.start(library, episode, System.currentTimeMillis())
                        if (queue == null) notice = "Episode expired"
                    },
                ) { Text("$action   ·   ${episode.number}   ${episode.title}") }
            }
            Button(
                onClick = { autoplay = !autoplay },
                modifier = if (available.isEmpty()) Modifier.focusRequester(focus) else Modifier,
            ) {
                Text(if (autoplay) "Autoplay on" else "Autoplay off")
            }
            if (notice.isNotEmpty()) Text(notice, color = Color.White)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button(onClick = updates::onSelect) { Text(updates.label) }
                Text("v${BuildConfig.VERSION_NAME}", color = Color.LightGray)
            }
            if (updates.message.isNotEmpty()) Text(updates.message, color = Color.White)
        }
        LaunchedEffect(Unit) { focus.requestFocus() }
    }

    @Composable
    private fun Watch(session: Queue) {
        val episode = session.current
        val player = remember { ExoPlayer.Builder(this).build() }
        val focus = remember { FocusRequester() }
        var playing by remember { mutableStateOf(true) }
        var countdown by remember { mutableIntStateOf(0) }
        fun advance() {
            if (queue !== session) return
            val next = session.next(System.currentTimeMillis()) ?: return stop("Finished")
            selected = next.current
            positions.remove(selected.id)
            queue = next
        }

        DisposableEffect(player) {
            activePlayer = player
            val listener = object : Player.Listener {
                override fun onPlayWhenReadyChanged(ready: Boolean, reason: Int) {
                    playing = ready
                }

                override fun onPlaybackStateChanged(state: Int) {
                    if (queue !== session || state != Player.STATE_ENDED) return
                    positions.remove(episode.id)
                    if (autoplay && session.next(System.currentTimeMillis()) != null) {
                        countdown = 5
                    } else {
                        stop("Finished")
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (queue === session) stop("Playback failed (${error.errorCodeName}). Choose an episode.")
                }
            }
            player.addListener(listener)
            player.setMediaItem(episode.mediaItem(), positions[episode.id] ?: 0L)
            player.prepare()
            player.play()
            onDispose {
                if (player.playbackState != Player.STATE_ENDED && player.playerError == null) {
                    positions[episode.id] = player.currentPosition
                }
                player.removeListener(listener)
                player.release()
                activePlayer = null
            }
        }
        LaunchedEffect(captions) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setPreferredTextLanguage("en")
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, !captions)
                .build()
        }
        val ended = countdown > 0
        LaunchedEffect(ended) {
            focus.requestFocus()
            if (ended) {
                while (countdown > 1) {
                    delay(1000)
                    countdown--
                }
                delay(1000)
                advance()
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(episode.title, color = Color.White)
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp),
                factory = { context ->
                    PlayerView(context).also {
                        it.useController = false
                        it.isFocusable = false
                        it.player = player
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (ended) {
                    Button(onClick = { stop() }, modifier = Modifier.focusRequester(focus)) {
                        Text("Cancel next ($countdown)")
                    }
                } else {
                    Button(
                        modifier = Modifier.focusRequester(focus),
                        onClick = { player.playWhenReady = !player.playWhenReady },
                    ) { Text(if (playing) "Pause" else "Play") }
                    Button(onClick = { player.seekBack() }) { Text("Rewind") }
                    Button(onClick = { player.seekForward() }) { Text("Forward") }
                    Button(onClick = { captions = !captions }) {
                        Text(if (captions) "CC on" else "CC off")
                    }
                }
                if (session.next(System.currentTimeMillis()) != null) {
                    Button(onClick = { advance() }) { Text("Next") }
                }
                Button(onClick = { stop() }) { Text("Stop") }
            }
        }
    }
}
