package hires.vppdangngoan.vthiresaudio

import android.net.Uri
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.media3.common.MediaItem
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The seek bar stands on its own above the buttons: dragging it seeks once, to where the finger is. */
class NowPlayingSeekTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val db get() = MusicDatabaseProvider.get(context)
    private lateinit var file: File
    private lateinit var controller: PlaybackController
    private var sourceId = 0L
    private var trackId = 0L

    @Before fun openPausedSong() {
        val size = 44_100 * 2 * SECONDS
        file = File(context.cacheDir, "seek-test.wav")
        file.writeBytes(ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).put("RIFF".toByteArray()).putInt(36 + size)
            .put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(44_100).putInt(88_200).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(size).array())
        val uri = Uri.fromFile(file).toString()
        runBlocking {
            sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "Seek test", type = "local", rootUri = "file://seek-test"))
            trackId = db.trackDao().upsert(TrackEntity(sourceId = sourceId, uri = uri, title = "Seek test", durationMs = SECONDS * 1000L))
        }
        compose.runOnUiThread {
            controller = PlaybackController(context)
            controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build()))
        }
        compose.waitUntil(20_000) { runCatching { compose.onAllNodesWithText("Đang phát").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
        compose.onNodeWithText("Đang phát").performClick()
        compose.waitUntil(20_000) { controller.snapshot.value.currentUri == uri && controller.progress.value.durationMs > 0 }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Tiến trình ca khúc").fetchSemanticsNodes().isNotEmpty() }
    }

    @After fun cleanUp() {
        if (::controller.isInitialized) compose.runOnUiThread { controller.clearQueue(); controller.release() }
        runBlocking {
            db.musicSourceDao().deleteHistory(sourceId)
            db.trackDao().deleteById(trackId)
            db.musicSourceDao().deleteSource(sourceId)
        }
        file.delete()
    }

    @Test fun draggingTheSeekBarSeeksToTheFinger() {
        compose.onAllNodesWithContentDescription("Tiến trình ca khúc").onFirst().performTouchInput {
            down(Offset(width * .1f, height / 2f))
            repeat(10) { moveBy(Offset(width * .04f, 0f)) }
            up()
        }
        compose.waitUntil(5_000) { controller.progress.value.positionMs > 0 }
        val expected = SECONDS * 1000L / 2
        val actual = controller.progress.value.positionMs
        assertTrue("expected about $expected, was $actual", actual in expected - 2_000..expected + 2_000)
    }

    @Test fun theSleepTimerIsShownAndCanBeCancelled() {
        compose.runOnUiThread { controller.setSleepTimerMinutes(15) }
        compose.waitUntil(5_000) { controller.sleepTimer.value.endsAtMs != null }
        // The label ticks on the test's own clock, so either of the first two minutes will do.
        compose.waitUntil(10_000) { listOf("15:00", "14:").any { compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().isNotEmpty() } }
        compose.runOnUiThread { controller.setSleepTimerSongs(1) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Hết bài này").fetchSemanticsNodes().isNotEmpty() }
        compose.runOnUiThread { controller.cancelSleepTimer() }
        compose.waitUntil(5_000) { !controller.sleepTimer.value.active }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Hẹn giờ").fetchSemanticsNodes().isNotEmpty() }
    }

    private companion object { const val SECONDS = 60 }
}
