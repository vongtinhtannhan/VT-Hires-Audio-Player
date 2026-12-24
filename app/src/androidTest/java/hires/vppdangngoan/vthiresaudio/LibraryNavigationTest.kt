package hires.vppdangngoan.vthiresaudio

import android.content.Context
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class LibraryNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs get() = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
    private val db get() = MusicDatabaseProvider.get(context)
    private var sourceId = 0L
    private var sort: String? = null

    // Sorts before anything else by title; "zz" is the most recently added.
    private val first = "00 nav first"
    private val second = "00 nav second"

    @Before fun addSongs() = runBlocking {
        sort = prefs.getString("library_sort", null)
        sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "Navigation test", type = "local", rootUri = "file://nav-test"))
        db.trackDao().upsertAll(listOf(first, second).mapIndexed { i, title ->
            TrackEntity(sourceId = sourceId, uri = "file://nav-test/$i.wav", title = title, durationMs = 60_000L, dateAdded = 4_000_000_000_000L + i)
        })
        Unit
    }

    @After fun cleanUp() {
        runBlocking { db.musicSourceDao().removeSourceAndLibrary(sourceId) }
        prefs.edit().apply { if (sort == null) remove("library_sort") else putString("library_sort", sort) }.commit()
    }

    private fun waitFor(text: String) = compose.waitUntil(15_000) { runCatching { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
    private fun gone(text: String) = compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    @Test fun aTabKeepsItsPlaceAndBackStillLeadsHome() {
        waitFor("Thư viện")
        compose.onNodeWithText("Thư viện").performClick()
        waitFor("Thư mục")
        compose.onNodeWithText("Thư mục").performClick().assertIsSelected()
        compose.onNodeWithText("Cài đặt").performClick()
        gone("Thư mục")
        compose.onNodeWithText("Thư viện").performClick()
        waitFor("Thư mục")
        compose.onNodeWithText("Thư mục").assertIsSelected()
        // Now Playing opens on top of the library, not instead of it.
        compose.onNodeWithText("Đang phát").performClick()
        gone("Thư mục")
        pressBack()
        waitFor("Thư mục")
        compose.onNodeWithText("Thư mục").assertIsSelected()
        pressBack()
        gone("Thư mục")
        compose.onNodeWithText("Trang chủ").assertIsSelected()
    }

    @Test fun sortingAndSelectingSongs() {
        waitFor("Thư viện")
        compose.onNodeWithText("Thư viện").performClick()
        waitFor(first)
        compose.onNodeWithContentDescription("Bộ lọc").performClick()
        waitFor("Mới thêm")
        compose.onNodeWithText("Mới thêm").performClick()
        pressBack()
        compose.waitUntil(15_000) {
            val top = { title: String -> compose.onAllNodesWithText(title).fetchSemanticsNodes().firstOrNull()?.positionInRoot?.y }
            val newest = top(second); val older = top(first)
            newest != null && older != null && newest < older
        }
        assertEquals("added", prefs.getString("library_sort", null))

        compose.onNodeWithText(first).performTouchInput { longClick() }
        waitFor("Đã chọn 1")
        compose.onNodeWithText(second).performClick()
        waitFor("Đã chọn 2")
        compose.onNodeWithContentDescription("Thao tác khác với các bài đã chọn").performClick()
        compose.onNodeWithText("Yêu thích").performClick()
        gone("Đã chọn 2")
        compose.waitUntil(5_000) { runBlocking { listOf("0", "1").all { db.trackDao().findByUri("file://nav-test/$it.wav")?.isFavorite == true } } }
        compose.onNodeWithText(first).performTouchInput { longClick() }
        waitFor("Đã chọn 1")
        pressBack()
        gone("Đã chọn 1")
        compose.onNodeWithText(first).assertExists()
    }
}
