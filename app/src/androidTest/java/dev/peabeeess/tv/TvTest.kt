package dev.peabeeess.tv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.tv.material3.MaterialTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TvTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun tvLauncherHasBannerAndIcon() {
        val context = ui.activity.applicationContext
        val packages = context.packageManager
        val intent = packages.getLeanbackLaunchIntentForPackage(context.packageName)
        assertNotNull(intent)
        val activity = packages.getActivityInfo(intent!!.component!!, 0)
        val banner = requireNotNull(activity.loadBanner(packages))
        assertTrue(banner.intrinsicWidth > 0)
        assertEquals(16f / 9f, banner.intrinsicWidth.toFloat() / banner.intrinsicHeight, .02f)
        val icon = activity.loadIcon(packages)
        assertEquals(icon.intrinsicWidth, icon.intrinsicHeight)
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            assertTrue(icon is android.graphics.drawable.AdaptiveIconDrawable)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun remoteEditionPickerStartsOnSavedChoiceAndConfirmsWithCenter() {
        var selection by mutableStateOf(Edition.Signed)
        var open by mutableStateOf(true)
        ui.setContent {
            MaterialTheme {
                if (open) EditionPicker(selection, { open = false }) { selection = it }
            }
        }
        ui.waitUntilExactlyOneExists(hasText("ASL only", substring = true) and isFocused(), 5_000)
        val signed = ui.onNodeWithText("ASL only", substring = true)
        signed.assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        ui.onNodeWithText("Hide ASL").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        ui.runOnIdle {
            assertEquals(Edition.Standard, selection)
            assertFalse(open)
            open = true
        }
        ui.waitUntilExactlyOneExists(hasText("Hide ASL", substring = true) and isFocused(), 5_000)
        ui.onNodeWithText("Hide ASL", substring = true).assertIsFocused()
    }

    @Test fun remoteSearchDetailsReturnAndRetry() {
        val results = Route(Tab.Search)
        var viewing by mutableStateOf<String?>(null)
        var error by mutableStateOf(false)
        var press: (Int) -> Boolean = { false }
        val entries = (1..12).map { id -> Tile("Video $id") { viewing = "Details $id" } }
        ui.setContent {
            MaterialTheme {
                if (viewing != null) Label(viewing!!)
                else TvLayout(results, if (error) listOf(Strip("retry", listOf(Tile("Retry") { error = false })))
                else listOf(Strip("search", listOf(Tile("Search titles") {})), Strip("results", entries)),
                    "Find a show", "", null, {}, {}) { press = it }
            }
        }
        fun key(code: Int) = ui.runOnIdle { assertTrue(press(code)) }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(9) { key(KeyEvent.KEYCODE_DPAD_RIGHT) }
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        ui.onNodeWithText("Details 10").assertIsDisplayed()
        ui.runOnIdle { viewing = null }
        ui.onNodeWithText("Video 10").assertIsDisplayed().assertIsSelected()
        ui.runOnIdle { error = true }
        ui.onNodeWithText("Retry").assertIsDisplayed()
        key(KeyEvent.KEYCODE_DPAD_CENTER)
        ui.onNodeWithText("Video 10").assertIsDisplayed()
    }

    @Test fun metadataOutagePreservesClassificationAndPlaybackOrder() {
        val context = ui.activity.applicationContext
        val db = Room.inMemoryDatabaseBuilder(context, Library::class.java).build()
        try {
            runBlocking {
                val dao = db.dao()
                val path = KidsApi.program("fiction")
                val show = Show("fiction", "Fiction", path, "", "", "", api = path)
                val input = (1..3).map { id ->
                    Video("pbs-$id", "Story $id", path, show.id, show.title, "fullEpisode", "", "", 60,
                        0, rank = id, mediaId = id.toString())
                }
                val success = PbsGraph(post = {
                    val results = input.mapIndexed { index, v ->
                        val type = if (index == 1) "podcast" else "fullEpisode"
                        """"v$index":{"videoType":"$type","mediaManagerAsset":{
                          "legacy_tp_media_id":"${v.mediaId}","season_number":1,"episode_number":${3-index}}}"""
                    }
                    """{"data":{${results.joinToString(",")}}}"""
                })
                dao.merge(success.enrich(show, input), true)
                val failure = PbsGraph(post = { throw java.io.IOException("offline") })
                dao.merge(failure.enrich(show, input), true)
                val stored = dao.series(show.id)
                assertEquals("podcast", stored[1].kind)
                assertEquals(listOf("pbs-3", "pbs-1"),
                    playlist(stored, stored.last(), Rules(full = true), now()).map { it.id })
                val pbs = QueueSettings(order = EpisodeOrder.Pbs)
                assertEquals(listOf("pbs-1", "pbs-3"),
                    playlist(stored, stored.first(), Rules(), now(), pbs).map { it.id })
                assertEquals(listOf("pbs-3"),
                    playlist(stored, stored.last(), Rules(), now(), pbs.copy(loop = false)).map { it.id })
            }
        } finally {
            db.close()
        }
    }

    @Test fun savedProgressSurvivesReopenAndCatalogRefresh() {
        val context = ui.activity.applicationContext
        val name = "catalog-test-only.db"
        fun open() = Room.databaseBuilder(context, Library::class.java, name).build()
        val video = demoVideos().first()
        context.deleteDatabase(name)
        try {
            runBlocking {
                val db = open()
                db.dao().merge(listOf(video), true)
                db.dao().edit(video.id) { it.copy(position = 5000, favorite = true) }
                db.close()
                val reopened = open()
                val dao = reopened.dao()
                dao.collection("mix", listOf(video))
                assertEquals(video.id, dao.pageVideos("mix").single().id)
                assertEquals(video.id, dao.find(searchQuery("Sun"), 0).single().id)
                assertEquals(5000L, dao.mark(video.id)?.position)
                dao.clearHistory()
                assertEquals(0L, dao.mark(video.id)?.position)
                assertTrue(dao.mark(video.id)!!.favorite)
                reopened.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
