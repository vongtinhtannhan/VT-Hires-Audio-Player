package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import android.os.Looper
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.NavidromeStreamingSettings
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class DataSaverCachePolicyTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun rapidOnThenOffDoesNotCancelTheRemainingCacheJob() = runBlocking {
        val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
        val key = NavidromeStreamingSettings.KEY_DATA_SAVER
        prefs.edit().putBoolean(key, false).commit()
        val started = CompletableDeferred<Unit>()
        val work = async { warmOriginalUnlessDataSaver(context) { started.complete(Unit); awaitCancellation() } }
        started.await()
        prefs.edit().putBoolean(key, true).commit()
        shadowOf(Looper.getMainLooper()).idle()
        prefs.edit().putBoolean(key, false).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(withTimeout(5000) { work.await() })
        assertEquals(File("next-track"), warmOriginalUnlessDataSaver(context) { File("next-track") })
        currentCoroutineContext().ensureActive()
    }

    @Test fun enabledDataSaverNeverStartsAnAutomaticOriginalDownload() = runBlocking {
        context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, true).commit()
        var called = false
        assertNull(warmOriginalUnlessDataSaver(context) { called = true; File("unused") })
        assertFalse(called)
    }

    @Test fun switchingOnCancelsAndDrainsOnlyTheAutomaticTransfer() = runBlocking {
        val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, false).commit()
        val started = CompletableDeferred<Unit>()
        var cleaned = false
        val work = async { warmOriginalUnlessDataSaver(context) {
            started.complete(Unit)
            try { awaitCancellation() } finally { cleaned = true }
        } }
        started.await()
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, true).commit()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(withTimeout(5000) { work.await() })
        assertTrue(cleaned)
        currentCoroutineContext().ensureActive()
    }
}
