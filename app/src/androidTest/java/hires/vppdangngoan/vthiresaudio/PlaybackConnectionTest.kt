package hires.vppdangngoan.vthiresaudio

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackConnectionTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val preferences get() = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE)
    private var savedState: Map<String, *> = emptyMap<String, Any>()
    private val controllers = mutableListOf<PlaybackController>()
    private var audio: File? = null
    private var fixtureTrackId: Long? = null
    private var fixtureSourceId: Long? = null

    @Before fun saveState() { savedState = preferences.all.toMap() }

    @After fun cleanUp() = runBlocking {
        withContext(Dispatchers.Main) {
            controllers.forEach { it.pause(); it.clearQueue(); it.release() }
        }
        fixtureSourceId?.let { MusicDatabaseProvider.get(context).musicSourceDao().deleteHistory(it) }
        fixtureTrackId?.let { MusicDatabaseProvider.get(context).trackDao().deleteById(it) }
        fixtureSourceId?.let { MusicDatabaseProvider.get(context).musicSourceDao().deleteSource(it) }
        audio?.delete()
        preferences.edit().apply {
            listOf("queue", "index", "position", "repeat", "shuffle").forEach { key ->
                when (val value = savedState[key]) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Boolean -> putBoolean(key, value)
                    null -> remove(key)
                }
            }
        }.commit()
        Unit
    }

    private fun silentItem(): MediaItem {
        val dataSize = 44_100 * 2 * 8
        val bytes = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        bytes.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(44_100)
            .putInt(88_200).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize)
        val file = File.createTempFile("connection-test-", ".wav", context.cacheDir)
        audio = file
        file.writeBytes(bytes.array())
        val uri = Uri.fromFile(file).toString()
        return MediaItem.Builder().setMediaId(uri).setUri(uri).build()
    }

    private fun newController() = PlaybackController(context).also { controllers += it }

    private suspend fun registerLibraryItem(item: MediaItem): String {
        val database = MusicDatabaseProvider.get(context)
        val type = requireNotNull(audio).nameWithoutExtension
        val sourceId = database.musicSourceDao().upsert(MusicSourceEntity(name = "Connection test", type = type, rootUri = item.mediaId))
        fixtureSourceId = sourceId
        fixtureTrackId = database.trackDao().upsert(TrackEntity(sourceId = sourceId, uri = item.mediaId, title = "Connection test", durationMs = 8_000))
        return type
    }

    private suspend fun awaitFirstSnapshot(controller: PlaybackController) {
        // Samsung has an output device even while paused. This distinguishes
        // the initial placeholder from the first connected-player snapshot
        // without changing the user's repeat/shuffle settings as a test signal.
        withTimeout(15_000) { while (controller.snapshot.value.outputDevice == null) delay(50) }
        withContext(Dispatchers.Main) { Unit }
    }

    @Test fun pauseBeforeConnectionCancelsPendingPlay() = runBlocking {
        val item = silentItem()
        val controller = withContext(Dispatchers.Main) {
            newController().also { it.setQueue(listOf(item)); it.play(); it.pause() }
        }
        withTimeout(15_000) { while (controller.snapshot.value.currentUri != item.mediaId) delay(50) }
        delay(750)
        assertFalse("Pause before connection must cancel the earlier play request", controller.snapshot.value.isPlaying)
    }

    @Test fun clearBeforeConnectionDiscardsPendingQueue() = runBlocking {
        val item = silentItem()
        val controller = withContext(Dispatchers.Main) {
            newController().also { it.setQueue(listOf(item)); it.play(); it.clearQueue() }
        }
        awaitFirstSnapshot(controller)
        delay(250)
        assertTrue("Clear before connection must not resurrect the pending queue", controller.snapshot.value.queue.isEmpty())
        assertFalse(controller.snapshot.value.isPlaying)
    }

    @Test fun pauseBeforeConnectionAlsoCancelsLibraryAutoplay() = runBlocking {
        val item = silentItem()
        val type = registerLibraryItem(item)
        val controller = withContext(Dispatchers.Main) {
            newController().also { it.playLibraryQueue(type, item.mediaId); it.pause() }
        }
        withTimeout(15_000) { while (controller.snapshot.value.currentUri != item.mediaId) delay(50) }
        delay(750)
        assertFalse("Pause must also cancel a pending library autoplay request", controller.snapshot.value.isPlaying)
    }

    @Test fun newerDirectQueueReplacesOlderPendingLibraryRequest() = runBlocking {
        val item = silentItem()
        val type = registerLibraryItem(item)
        val manual = item.buildUpon().setMediaId("manual:${item.mediaId}").build()
        val controller = withContext(Dispatchers.Main) {
            newController().also { it.playLibraryQueue(type, item.mediaId); it.setQueue(listOf(manual)) }
        }
        withTimeout(15_000) { while (controller.snapshot.value.currentUri != manual.mediaId) delay(50) }
        delay(1_000)
        assertEquals("The newest queue request must win", manual.mediaId, controller.snapshot.value.currentUri)
    }

    @Test fun progressPollingSleepsWithoutObserversAndResumesImmediately() = runBlocking {
        val item = silentItem()
        registerLibraryItem(item)
        val controller = withContext(Dispatchers.Main) { newController() }
        awaitFirstSnapshot(controller)
        var observer = launch(Dispatchers.Main) { controller.progress.collect {} }
        try {
            withContext(Dispatchers.Main) { controller.setQueue(listOf(item)); controller.play() }
            withTimeout(15_000) { while (!controller.snapshot.value.isPlaying || controller.progress.value.positionMs < 250) delay(50) }
            observer.cancelAndJoin()
            delay(150)
            val frozen = controller.progress.value.positionMs
            val samples = mutableSetOf<Long>()
            repeat(14) { samples += controller.progress.value.positionMs; delay(50) }
            assertTrue("Hidden UI must not receive 100 ms ticks (5 s maintenance may still publish)", samples.size <= 2)
            observer = launch(Dispatchers.Main) { controller.progress.collect {} }
            withTimeout(2_000) { while (controller.progress.value.positionMs < frozen + 300) delay(25) }
            withContext(Dispatchers.Main) { controller.pause(); controller.seekTo(2_000) }
            withTimeout(2_000) { while (controller.progress.value.positionMs !in 1_950..2_050) delay(25) }
            assertFalse(controller.snapshot.value.isPlaying)
        } finally { observer.cancelAndJoin() }
    }

    @Test fun existingNavidromeTrackStartsAndSeeks() = runBlocking {
        org.junit.Assume.assumeTrue("Live NAS test is opt-in: pass nas_data_saver=true/false", InstrumentationRegistry.getArguments().containsKey("nas_data_saver"))
        val db = MusicDatabaseProvider.get(context)
        val uri = withContext(Dispatchers.IO) {
            db.openHelper.readableDatabase.query("SELECT uri FROM library_tracks WHERE uri LIKE 'navidrome:%' AND durationMs BETWEEN 120000 AND 600000 ORDER BY id LIMIT 1").use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
        org.junit.Assume.assumeTrue("No configured Navidrome music on this device", uri != null)
        val controller = withContext(Dispatchers.Main) { newController() }
        awaitFirstSnapshot(controller)
        val observer = launch(Dispatchers.Main) { controller.progress.collect {} }
        val quality = InstrumentationRegistry.getArguments().getString("nas_data_saver")
        val playerPrefs = context.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
        val oldQuality = playerPrefs.all["navidrome_aac_128_enabled"] as? Boolean
        if (quality != null) playerPrefs.edit().putBoolean("navidrome_aac_128_enabled", quality.toBooleanStrict()).commit()
        var stage = "start"
        val metrics = android.os.Bundle()
        try {
            val start = android.os.SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) {
                controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri!!).setUri(uri).build()))
                controller.play()
            }
            withTimeout(30_000) { while (!controller.snapshot.value.isPlaying || controller.progress.value.positionMs < 250) delay(25) }
            val started = android.os.SystemClock.elapsedRealtime() - start
            metrics.putLong("nas_start_to_playing_ms", started)
            metrics.putBoolean("aac128_requested", controller.snapshot.value.aac128Requested)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, metrics)
            stage = "seek"
            val seekStart = android.os.SystemClock.elapsedRealtime()
            withContext(Dispatchers.Main) { controller.seekTo(60_000) }
            delay(250)
            withTimeout(30_000) { while (!controller.snapshot.value.isPlaying || controller.progress.value.positionMs < 59_000) delay(25) }
            val resumed = android.os.SystemClock.elapsedRealtime() - seekStart
            assertNull("Configured NAS playback must not report an error", controller.snapshot.value.errorMessage)
            val result = android.os.Bundle().apply {
                putLong("nas_start_to_playing_ms", started)
                putLong("nas_seek_to_playing_ms", resumed)
                putBoolean("aac128_requested", controller.snapshot.value.aac128Requested)
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(0, result)
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            metrics.putString("timeout_stage", stage)
            metrics.putLong("position_ms_at_timeout", controller.progress.value.positionMs)
            metrics.putBoolean("player_reported_error", controller.snapshot.value.errorMessage != null)
            InstrumentationRegistry.getInstrumentation().sendStatus(0, metrics)
            throw timeout
        } finally {
            observer.cancelAndJoin()
            if (quality != null) playerPrefs.edit().apply {
                if (oldQuality == null) remove("navidrome_aac_128_enabled") else putBoolean("navidrome_aac_128_enabled", oldQuality)
            }.commit()
        }
    }

    @Test fun removingLastItemDoesNotRestoreItInNextController() = runBlocking {
        val item = silentItem()
        val dao = MusicDatabaseProvider.get(context).trackDao()
        fixtureTrackId = dao.upsert(TrackEntity(sourceId = -1, uri = item.mediaId, title = "Connection test", durationMs = 8_000))
        val first = withContext(Dispatchers.Main) { newController().also { it.setQueue(listOf(item)) } }
        withTimeout(15_000) { while (first.snapshot.value.currentUri != item.mediaId) delay(50) }
        withContext(Dispatchers.Main) { first.removeQueueItem(0) }
        withTimeout(5_000) { while (first.snapshot.value.queue.isNotEmpty()) delay(50) }
        withContext(Dispatchers.Main) {
            assertFalse("Removing the last item must clear saved playback state", preferences.contains("queue"))
        }
        withContext(Dispatchers.Main) { first.release() }
        val second = withContext(Dispatchers.Main) { newController() }
        awaitFirstSnapshot(second)
        delay(250)
        assertTrue("Removing the last item must leave the next controller's queue empty", second.snapshot.value.queue.isEmpty())
        assertFalse("An empty queue must not remain in saved playback state", preferences.contains("queue"))
    }
}
