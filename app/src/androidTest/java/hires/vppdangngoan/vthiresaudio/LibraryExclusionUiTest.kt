package hires.vppdangngoan.vthiresaudio

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryExclusionUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val database get() = MusicDatabaseProvider.get(context)
    private val title = "000 VT Exclusion test"
    private val folder = "VT Exclusion test folder"
    private var sourceId: Long? = null
    private var trackId: Long? = null
    private var file: File? = null

    @Before fun createFixture() = runBlocking {
        val fixture = File.createTempFile("library-exclusion-", ".wav", context.cacheDir)
        file = fixture
        fixture.writeText("Library exclusion test: this file must not be deleted")
        val source = database.musicSourceDao().upsert(MusicSourceEntity(name = "Exclusion test", type = "test", rootUri = Uri.fromFile(fixture).toString()))
        sourceId = source
        trackId = database.trackDao().upsert(TrackEntity(sourceId = source, uri = Uri.fromFile(fixture).toString(), title = title, folder = folder, folderPath = "/$folder", isFavorite = true, playCount = 7))
        Unit
    }

    @After fun cleanFixture() = runBlocking {
        val source = sourceId
        if (source != null) database.libraryExclusionDao().getAll().filter { it.sourceId == source }.forEach { database.libraryExclusionDao().allowAgain(it) }
        trackId?.let { database.trackDao().deleteById(it) }
        source?.let { database.musicSourceDao().deleteSource(it) }
        file?.delete()
        Unit
    }

    private fun openExcludedItems() {
        compose.onNodeWithContentDescription("Thêm").performClick()
        compose.onNodeWithText("Mục đã loại").performClick()
    }

    private fun confirmExclusion() {
        compose.onNodeWithText("Loại khỏi thư viện").performClick()
        compose.onNodeWithText("Loại khỏi thư viện?").assertIsDisplayed()
        compose.onNodeWithText("Loại khỏi thư viện").performClick()
    }

    @Test fun songAndFolderCanBeExcludedAndRestoredWithoutDeletingFile() {
        compose.onNodeWithText("Thư viện").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Tùy chọn bài hát $title").performClick()
        confirmExclusion()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isEmpty() }
        assertTrue(requireNotNull(file).exists())
        openExcludedItems()
        compose.onNodeWithContentDescription("Khôi phục $title").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Khôi phục $title").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Đóng").performClick()
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText("Thư mục").performClick()
        compose.onNodeWithContentDescription("Tùy chọn thư mục $folder").performClick()
        confirmExclusion()
        compose.waitUntil(10_000) { compose.onAllNodesWithText(folder).fetchSemanticsNodes().isEmpty() }
        openExcludedItems()
        compose.onNodeWithContentDescription("Khôi phục $folder").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Khôi phục $folder").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Đóng").performClick()
        compose.onNodeWithText(folder).assertIsDisplayed()
        val stored = runBlocking { database.trackDao().findByUri(Uri.fromFile(requireNotNull(file)).toString()) }
        assertTrue(requireNotNull(stored).isFavorite)
        assertEquals(7, stored.playCount)
        assertEquals("Library exclusion test: this file must not be deleted", requireNotNull(file).readText())
    }
}
