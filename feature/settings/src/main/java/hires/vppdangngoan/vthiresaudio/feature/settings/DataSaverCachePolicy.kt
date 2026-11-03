package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import android.content.SharedPreferences
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.NavidromeStreamingSettings
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Stop only the automatic Navidrome transfer, preserving the rest of a cache job. */
internal suspend fun warmOriginalUnlessDataSaver(context: Context, download: suspend () -> File): File? = coroutineScope {
    val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
    val key = NavidromeStreamingSettings.KEY_DATA_SAVER
    val cancelledByDataSaver = java.util.concurrent.atomic.AtomicBoolean(false)
    val transfer = async(start = CoroutineStart.LAZY) { if (prefs.getBoolean(key, false)) null else download() }
    val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
        if (changed == key && prefs.getBoolean(key, false)) {
            cancelledByDataSaver.set(true)
            transfer.cancel()
        }
    }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    try { transfer.await() }
    catch (cancelled: CancellationException) {
        currentCoroutineContext().ensureActive() // External cancellation must still propagate.
        if (cancelledByDataSaver.get()) null else throw cancelled
    } finally { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
}
