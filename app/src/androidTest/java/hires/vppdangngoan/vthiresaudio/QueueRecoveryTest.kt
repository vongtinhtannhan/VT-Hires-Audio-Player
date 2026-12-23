package hires.vppdangngoan.vthiresaudio

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/** A file that cannot be played must not end the listening session. */
@RunWith(AndroidJUnit4::class)
class QueueRecoveryTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val files = mutableListOf<File>()
    private lateinit var controller: PlaybackController
    private val db get() = MusicDatabaseProvider.get(context)
    private var sourceId = 0L
    private val trackIds = mutableListOf<Long>()

    @After fun cleanUp() = runBlocking {
        withContext(Dispatchers.Main) { if (::controller.isInitialized) { controller.pause(); controller.clearQueue(); controller.release() } }
        files.forEach { it.delete() }
        db.musicSourceDao().deleteHistory(sourceId)
        trackIds.forEach { db.trackDao().deleteById(it) }
        db.musicSourceDao().deleteSource(sourceId)
        context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).edit().remove("queue").commit()
        Unit
    }

    private fun item(file: File) = Uri.fromFile(file).toString().let { MediaItem.Builder().setMediaId(it).setUri(it).build() }
    private fun missing(index: Int) = item(File(context.cacheDir, "recovery-missing-$index.wav"))
    private fun silent(): MediaItem {
        val size = 44_100 * 2 * 20
        val bytes = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(44_100).putInt(88_200).putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
        return item(File.createTempFile("recovery-", ".wav", context.cacheDir).also { files += it; it.writeBytes(bytes.array()) })
    }

    private suspend fun play(items: List<MediaItem>) {
        // The playback service only accepts songs of the library.
        sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "Recovery test", type = "local", rootUri = "file://recovery-test"))
        items.forEachIndexed { index, item ->
            trackIds += db.trackDao().upsert(TrackEntity(sourceId = sourceId, uri = item.mediaId, title = "Recovery $index", durationMs = 20_000))
        }
        controller = withContext(Dispatchers.Main) { PlaybackController(context) }
        withTimeout(15_000) { while (controller.snapshot.value.outputDevice == null) delay(50) }
        withContext(Dispatchers.Main) { controller.setQueue(items); controller.play() }
    }

    private suspend fun awaitPlaying(uri: String) = withTimeout(30_000) {
        while (!controller.snapshot.value.isPlaying || controller.snapshot.value.currentUri != uri) delay(50)
    }

    @Test fun missingFileIsSkippedAndTheNextSongPlays() = runBlocking {
        val good = silent()
        play(listOf(missing(1), good))
        awaitPlaying(good.mediaId)
    }

    @Test fun aRowOfMissingFilesStopsInsteadOfRacingThroughTheQueue() = runBlocking {
        val good = silent()
        play((1..8).map(::missing) + good)
        // Media3 itself retries a missing file for about three seconds before it reports the error.
        withTimeout(60_000) {
            while (controller.snapshot.value.currentUri != missing(6).mediaId || controller.snapshot.value.errorMessage == null) delay(50)
        }
        delay(5_000)
        assertEquals(missing(6).mediaId, controller.snapshot.value.currentUri)
        assertFalse(controller.snapshot.value.isPlaying)
        assertNotNull(controller.snapshot.value.errorMessage)
        // Pressing Next is a new request: it must play, not just change the title.
        withContext(Dispatchers.Main) { controller.next() }
        awaitPlaying(good.mediaId)
    }

    /**
     * Opt-in, because it switches the emulator's network off: serve a WAV of a minute or more from the
     * computer at about playing speed and pass `-e recovery_url http://10.0.2.2:<port>/song.wav`.
     */
    @Test fun playbackResumesWhereItStoppedWhenTheNetworkReturns() = runBlocking {
        val url = InstrumentationRegistry.getArguments().getString("recovery_url")
        org.junit.Assume.assumeTrue("needs recovery_url", url != null)
        fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
            InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).use { it.readBytes() }
        play(listOf(MediaItem.Builder().setMediaId(url!!).setUri(url).build()))
        awaitPlaying(url)
        val observer = launch(Dispatchers.Main) { controller.progress.collect {} }
        try {
            withTimeout(20_000) { while (controller.progress.value.positionMs < 4_000) delay(50) }
            shell("svc wifi disable"); shell("svc data disable")
            withTimeout(120_000) { while (controller.snapshot.value.errorMessage == null) delay(50) }
            val stoppedAt = controller.progress.value.positionMs
            delay(5_000)
            assertFalse(controller.snapshot.value.isPlaying)
            shell("svc wifi enable"); shell("svc data enable")
            awaitPlaying(url)
            delay(1_000)
            val resumedAt = controller.progress.value.positionMs
            assertEquals("resumed near $stoppedAt, was $resumedAt", stoppedAt.toDouble(), resumedAt.toDouble(), 5_000.0)
        } finally {
            shell("svc wifi enable"); shell("svc data enable")
            observer.cancel()
        }
    }
}
