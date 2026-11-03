package hires.vppdangngoan.vthiresaudio

import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.media3.common.MediaItem
import androidx.test.espresso.Espresso.pressBack
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.feature.player.NowPlayingScreen
import hires.vppdangngoan.vthiresaudio.ui.theme.VTHiresAudioPlayerTheme
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class LandscapeLyricsDialogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = compose.activity.applicationContext
    private var previous: Map<String, *> = emptyMap<String, Any>()
    private var sourceId: Long? = null
    private var trackId: Long? = null
    private var lyricId: Long? = null
    private var audio: File? = null

    @Before fun saveState() {
        previous = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).all.toMap()
    }

    @After fun cleanUp() = runBlocking {
        withContext(Dispatchers.Main) {
            compose.activity.playbackController.pause()
            compose.activity.playbackController.clearQueue()
            compose.activity.playbackController.release()
        }
        val db = MusicDatabaseProvider.get(context)
        sourceId?.let { db.musicSourceDao().deleteHistory(it) }
        trackId?.let { db.trackDao().deleteById(it) }
        sourceId?.let { db.musicSourceDao().deleteSource(it) }
        lyricId?.let { db.openHelper.writableDatabase.execSQL("DELETE FROM lyrics WHERE id = ?", arrayOf(it)) }
        audio?.delete()
        context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).edit().apply {
            listOf("queue", "index", "position", "repeat", "shuffle").forEach { key ->
                when (val value = previous[key]) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Boolean -> putBoolean(key, value)
                    else -> remove(key)
                }
            }
        }.commit()
        Unit
    }

    @Test fun fullscreenLyricsInLandscapeHasOneDialogAndClosesWithOneBack() = runBlocking {
        val bytes = ByteBuffer.allocate(44 + 88_200).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + 88_200).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(44_100).putInt(88_200)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(88_200)
        val file = File.createTempFile("landscape-lyric-", ".wav", context.cacheDir).also { audio = it; it.writeBytes(bytes.array()) }
        val uri = Uri.fromFile(file).toString()
        val db = MusicDatabaseProvider.get(context)
        sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "Performance test", type = "performance_fixture", rootUri = uri))
        lyricId = db.lyricsDao().upsert(LyricsEntity(uri = uri, content = "[00:00.00]Dòng lyric kiểm thử hiệu năng\n[00:10.00]Dòng tiếp theo", updatedAt = System.currentTimeMillis()))
        trackId = db.trackDao().upsert(TrackEntity(sourceId = sourceId!!, uri = uri, title = "Performance lyric fixture", durationMs = 1_000, lyricsId = lyricId))
        val controller = compose.activity.playbackController
        withTimeout(15_000) { while (controller.snapshot.value.outputDevice == null) delay(50) }
        withContext(Dispatchers.Main) {
            controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build()))
            controller.pause()
            val landscape = Configuration(compose.activity.resources.configuration).apply { orientation = Configuration.ORIENTATION_LANDSCAPE }
            compose.activity.setContent {
                VTHiresAudioPlayerTheme {
                    CompositionLocalProvider(LocalConfiguration provides landscape) { NowPlayingScreen(playbackController = controller) }
                }
            }
        }
        compose.waitUntil(15_000) { compose.onAllNodes(hasText("LYRIC") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("LYRIC").performClick()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals("Landscape must share the parent's fullscreen dialog", 1, compose.onAllNodes(isDialog()).fetchSemanticsNodes().size)
        pressBack()
        compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
    }
}
