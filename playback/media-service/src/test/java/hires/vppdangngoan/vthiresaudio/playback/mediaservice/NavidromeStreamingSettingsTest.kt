package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import hires.vppdangngoan.vthiresaudio.source.navidrome.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class NavidromeStreamingSettingsTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun switchDefaultsOffAndStrictUsesOriginalWithoutDiscardingThePreference() {
        val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        assertEquals(NavidromeStreamQuality.ORIGINAL, NavidromeStreamingSettings.quality(context))
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, true).commit()
        assertEquals(NavidromeStreamQuality.AAC_128, NavidromeStreamingSettings.quality(context))
        prefs.edit().putBoolean(UsbAudioPolicy.KEY_HIFI, true).putBoolean(UsbAudioPolicy.KEY_STRICT, true).commit()
        assertEquals(NavidromeStreamQuality.ORIGINAL, NavidromeStreamingSettings.quality(context))
        assertTrue(prefs.getBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, false))
        prefs.edit().putBoolean(UsbAudioPolicy.KEY_STRICT, false).commit()
        assertEquals(NavidromeStreamQuality.AAC_128, NavidromeStreamingSettings.quality(context))
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, false).commit()
        assertEquals(NavidromeStreamQuality.ORIGINAL, NavidromeStreamingSettings.quality(context))
    }

    @Test fun resolverChangesOnlyNetworkStreamsAndKeepsOriginalCacheOffline() = runBlocking {
        val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, true).commit()
        NavidromeCredentialVault.save(context, "https://nas", "user", "password").getOrThrow()
        val uri = NavidromeIdentity.uri("https://nas", "user", "song")
        assertEquals("aac", Uri.parse(resolvePlaybackDataUri(context, uri)).getQueryParameter("format"))
        assertEquals("128", Uri.parse(resolvePlaybackDataUri(context, uri)).getQueryParameter("maxBitRate"))
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, false).commit()
        assertEquals("raw", Uri.parse(resolvePlaybackDataUri(context, uri)).getQueryParameter("format"))
        prefs.edit().putBoolean(NavidromeStreamingSettings.KEY_DATA_SAVER, true).commit()
        val payload = uri.removePrefix("navidrome://")
        val file = File(context.filesDir, "navidrome-cache/${NavidromeDownloadManager.cacheKeyFor(payload)}.audio")
        file.parentFile!!.mkdirs(); file.writeText("offline original")
        assertEquals("file", Uri.parse(resolvePlaybackDataUri(context, uri)).scheme)
        assertEquals("content://media/song", resolvePlaybackDataUri(context, "content://media/song"))
        assertEquals("smb://1/song.flac", resolvePlaybackDataUri(context, "smb://1/song.flac"))
    }

    @Test fun presentationDistinguishesTheNetworkRequestFromACachedOriginal() {
        val uri = "navidrome://account/song"
        NavidromeStreamingSettings.recordResolution(uri, "https://nas/rest/stream.view?format=aac&maxBitRate=128")
        assertTrue(NavidromeStreamingSettings.aac128Requested(uri))
        assertTrue(NavidromeStreamingSettings.transportLabel("NAVIDROME", uri, false).contains("yêu cầu AAC 128"))
        NavidromeStreamingSettings.recordResolution(uri, "file:///cache/original.audio")
        assertFalse(NavidromeStreamingSettings.aac128Requested(uri))
        assertTrue(NavidromeStreamingSettings.transportLabel("NAVIDROME", uri, false).contains("không dùng dữ liệu nhạc mạng"))
        assertEquals("Đang tải dữ liệu", NavidromeStreamingSettings.transportLabel("NAVIDROME", uri, true))
        NavidromeStreamingSettings.clearResolution(uri)
    }
}
