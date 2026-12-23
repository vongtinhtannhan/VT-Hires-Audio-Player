package hires.vppdangngoan.vthiresaudio

import android.Manifest
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.feature.library.isReadablePlaybackUri
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaStorePlaybackTest {
    private var playbackController: PlaybackController? = null
    private var testAudio: java.io.File? = null
    private var syntheticTrackId: Long? = null
    private var savedPlaybackState: Map<String, *> = emptyMap<String, Any>()

    @Before
    fun savePlaybackState() {
        savedPlaybackState = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("playback_state", android.content.Context.MODE_PRIVATE).all.toMap()
    }

    @After
    fun tearDown() {
        runBlocking {
            withContext(Dispatchers.Main) {
                playbackController?.pause()
                if (syntheticTrackId != null) playbackController?.clearQueue()
                playbackController?.release()
            }
            syntheticTrackId?.let { id ->
                hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(
                    InstrumentationRegistry.getInstrumentation().targetContext,
                ).trackDao().deleteById(id)
            }
        }
        testAudio?.delete()
        val preferences = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("playback_state", android.content.Context.MODE_PRIVATE)
        preferences.edit().apply {
            listOf("queue", "index", "position", "repeat", "shuffle").forEach { key ->
                when (val value = savedPlaybackState[key]) {
                    is String -> putString(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Boolean -> putBoolean(key, value)
                    null -> remove(key)
                }
            }
        }.commit()
    }

    @Test
    fun pausedSeekAndResumeUpdateProgressForGeneratedAudio() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // Silent PCM avoids depending on personal music or MediaStore's IS_MUSIC flag.
        val dataSize = 44_100 * 2 * 8
        val wav = java.nio.ByteBuffer.allocate(44 + dataSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1.toShort()).putShort(1.toShort()).putInt(44_100)
            .putInt(88_200).putShort(2.toShort()).putShort(16.toShort())
            .put("data".toByteArray()).putInt(dataSize)
        val audio = java.io.File.createTempFile("progress-regression-", ".wav", context.cacheDir)
        testAudio = audio
        audio.writeBytes(wav.array())
        val uri = android.net.Uri.fromFile(audio).toString()
        // MediaSession accepts registered library identities, even for generated fixtures.
        syntheticTrackId = hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(context)
            .trackDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.TrackEntity(
                sourceId = 0, uri = uri, title = "Generated playback regression", durationMs = 8_000,
            ))
        val controller = withContext(Dispatchers.Main) { PlaybackController(context) }
        playbackController = controller
        withContext(Dispatchers.Main) {
            controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build()))
            controller.play()
        }
        withTimeout(15_000) {
            while (!controller.snapshot.value.isPlaying || controller.progress.value.positionMs < 500L) delay(50)
        }
        withContext(Dispatchers.Main) { controller.pause() }
        withTimeout(5_000) {
            while (controller.snapshot.value.isPlaying) delay(50)
        }
        // A pause-recovery heuristic used to resume explicit user pauses after
        // 250 ms. Observe the paused state past that callback before seeking.
        delay(750)
        assertTrue("An explicit pause must remain paused", !controller.snapshot.value.isPlaying)
        withContext(Dispatchers.Main) { controller.seekTo(0L) }
        withTimeout(5_000) {
            while (controller.progress.value.positionMs > 250L) delay(50)
        }
        assertTrue("Paused seek must not resume audio", !controller.snapshot.value.isPlaying)
        withContext(Dispatchers.Main) { controller.play() }
        withTimeout(5_000) {
            while (!controller.snapshot.value.isPlaying || controller.progress.value.positionMs <= 250L) delay(50)
        }
        assertNull(controller.snapshot.value.errorMessage)
    }

    @Test
    fun mediaStoreAudioCanBeOpenedAndPrepared() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            assumeTrue(
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val id = context.contentResolver.query(
            collection,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.IS_MUSIC}=1",
            null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0) else null
        }
        assumeTrue(id != null)
        val uri = android.content.ContentUris.withAppendedId(collection, requireNotNull(id)).toString()
        assertTrue("MediaStore URI is not readable: $uri", isReadablePlaybackUri(context, uri))

        // The session only plays songs the library knows.
        syntheticTrackId = hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(context)
            .trackDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.TrackEntity(sourceId = 0, uri = uri, title = "MediaStore playback"))
        val controller = withContext(Dispatchers.Main) { PlaybackController(context) }
        playbackController = controller
        withContext(Dispatchers.Main) {
            controller.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build()))
            controller.play()
        }

        // Stop at the first sign of playback: a short song may be over before a fixed wait ends.
        var started = false
        for (attempt in 0 until 75) {
            delay(200)
            val snapshot = controller.snapshot.value
            started = snapshot.isPlaying || controller.progress.value.positionMs > 0L
            if (started || snapshot.errorMessage != null) break
        }
        val snapshot = controller.snapshot.value
        assertNull("Media3 error: ${snapshot.errorMessage}", snapshot.errorMessage)
        assertTrue("Audio never started or advanced", started)

    }
}
