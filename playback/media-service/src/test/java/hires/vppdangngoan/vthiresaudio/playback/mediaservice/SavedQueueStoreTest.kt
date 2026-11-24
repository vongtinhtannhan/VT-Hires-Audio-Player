package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.util.Base64
import hires.vppdangngoan.vthiresaudio.core.common.SavedQueueStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SavedQueueStoreTest {
    private val context: Context = org.robolectric.RuntimeEnvironment.getApplication()

    @Before fun reset() {
        SavedQueueStore.clear(context)
        context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun roundTripKeepsOrderAndDuplicates() {
        val uris = listOf("content://a/1", "navidrome://x", "content://a/1", "smb://3/Music/song.flac")
        SavedQueueStore.write(context, uris)
        assertEquals(uris, SavedQueueStore.read(context))
    }

    @Test fun largeQueueDoesNotTouchSharedPreferences() {
        SavedQueueStore.write(context, List(20_000) { "content://media/external/audio/media/$it" })
        assertEquals(20_000, SavedQueueStore.read(context)?.size)
        assertFalse(context.getSharedPreferences("playback_state", Context.MODE_PRIVATE).contains("queue"))
    }

    @Test fun emptyWriteAndClearRemoveTheQueue() {
        SavedQueueStore.write(context, listOf("content://a/1"))
        SavedQueueStore.write(context, emptyList())
        assertNull(SavedQueueStore.read(context))
        SavedQueueStore.write(context, listOf("content://a/1"))
        SavedQueueStore.clear(context)
        assertNull(SavedQueueStore.read(context))
    }

    @Test fun legacyPreferenceQueueIsMigratedOnce() {
        val legacy = listOf("content://a/1", "content://a/2").joinToString("|") {
            Base64.encodeToString(it.toByteArray(), Base64.NO_WRAP)
        }
        val prefs = context.getSharedPreferences("playback_state", Context.MODE_PRIVATE)
        prefs.edit().putString("queue", legacy).commit()
        assertEquals(listOf("content://a/1", "content://a/2"), SavedQueueStore.read(context))
        assertFalse(prefs.contains("queue"))
        assertEquals(listOf("content://a/1", "content://a/2"), SavedQueueStore.read(context))
    }

    @Test fun uriWithLineBreakIsSkippedInsteadOfSplit() {
        SavedQueueStore.write(context, listOf("content://a/1", "content://bad\nuri", "content://a/2"))
        assertEquals(listOf("content://a/1", "content://a/2"), SavedQueueStore.read(context))
    }
}

