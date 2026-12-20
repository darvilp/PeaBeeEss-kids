package dev.peabeeess.tv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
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
