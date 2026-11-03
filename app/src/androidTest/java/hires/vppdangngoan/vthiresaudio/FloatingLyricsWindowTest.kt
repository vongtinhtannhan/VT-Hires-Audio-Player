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

class FloatingLyricsWindowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = compose.activity.applicationContext
    private var previous: Map<String, *> = emptyMap<String, Any>()
    private var savedLyrics: Map<String, *> = emptyMap<String, Any>()
    private var sourceId: Long? = null
    private var trackId: Long? = null
    private var lyricId: Long? = null
    private var audio: File? = null

    @Before fun saveState() {
        savedLyrics = context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).all.toMap()
        previous = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).all.toMap()
    }

    @After fun cleanUp() = runBlocking {
        withContext(Dispatchers.Main) {
            compose.activity.playbackController.pause()
            compose.activity.playbackController.clearQueue()
            compose.activity.playbackController.release()
        }
        context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).edit().apply {
            listOf("floating_enabled", "floating_font_size", "floating_background_transparency", "floating_text_color", "floating_x", "floating_y").forEach { key ->
                when (val value = savedLyrics[key]) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Boolean -> putBoolean(key, value)
                    else -> remove(key)
                }
            }
        }.commit()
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

    @Test fun overlayFollowsSeekSurvivesHomeAndCloses() = runBlocking {
        org.junit.Assume.assumeTrue(android.provider.Settings.canDrawOverlays(context))
        val dataSize = 88_200 * 30
        val bytes = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(44_100).putInt(88_200)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(dataSize)
        val file = File.createTempFile("floating-lyric-", ".wav", context.cacheDir).also { audio = it; it.writeBytes(bytes.array()) }
        val uri = Uri.fromFile(file).toString()
        val db = MusicDatabaseProvider.get(context)
        sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "Floating test", type = "floating_fixture", rootUri = uri))
        lyricId = db.lyricsDao().upsert(LyricsEntity(uri = uri, content = "[00:00]Floating first line\n[00:10]Floating second line", updatedAt = System.currentTimeMillis()))
        trackId = db.trackDao().upsert(TrackEntity(sourceId = sourceId!!, uri = uri, title = "Floating test", durationMs = 30_000, lyricsId = lyricId))
        val controller = compose.activity.playbackController
        val automation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val oldInfo = automation.serviceInfo
        automation.serviceInfo = android.accessibilityservice.AccessibilityServiceInfo().apply {
            flags = oldInfo.flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            eventTypes = oldInfo.eventTypes; feedbackType = oldInfo.feedbackType
        }
        fun nodes(value: String) = automation.windows.flatMap { it.root?.findAccessibilityNodeInfosByText(value).orEmpty() }
        suspend fun awaitText(value: String) { withTimeout(10_000) { while (nodes(value).isEmpty()) delay(100) } }
        try {
            context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).edit()
                .putInt("floating_font_size", 24).putInt("floating_background_transparency", 35)
                .putString("floating_text_color", "#FFE066").putBoolean("floating_enabled", true).commit()
            withTimeout(15_000) { while (controller.snapshot.value.outputDevice == null) delay(50) }
            withContext(Dispatchers.Main) {
                controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build()))
                controller.play()
            }
            awaitText("Floating first line")
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_MAIN)
                .addCategory(android.content.Intent.CATEGORY_HOME).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            delay(500)
            awaitText("Floating first line")
            withContext(Dispatchers.Main) { controller.seekTo(12_000); controller.pause() }
            awaitText("Floating second line")
            context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).edit()
                .putInt("floating_font_size", 120).putInt("floating_background_transparency", 100)
                .putString("floating_text_color", "#66FFFF").commit()
            awaitText("Floating second line")
            // Updating stored lyrics must refresh an already open popup, including while paused.
            db.lyricsDao().upsert(LyricsEntity(id = lyricId!!, uri = uri, content = "Plain floating lyrics", updatedAt = System.currentTimeMillis()))
            awaitText("Plain floating lyrics")
            fun findClose(node: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
                if (node == null) return null
                if (node.contentDescription?.toString() in listOf("Đóng lyric nổi", "Close floating lyrics")) return node
                for (index in 0 until node.childCount) findClose(node.getChild(index))?.let { return it }
                return null
            }
            val close = withTimeout(5000) {
                var found: android.view.accessibility.AccessibilityNodeInfo? = null
                while (found == null) { found = automation.windows.firstNotNullOfOrNull { findClose(it.root) }; if (found == null) delay(100) }
                found
            }
            assertTrue(close.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
            withTimeout(5000) { while (nodes("Plain floating lyrics").isNotEmpty()) delay(100) }
            assertFalse(context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).getBoolean("floating_enabled", true))
        } finally { automation.serviceInfo = oldInfo }
    }
}
