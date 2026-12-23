package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPresentationTest {
    @Test
    fun onlyRemoteItemsHoldTheWifiLock() {
        val local = androidx.media3.common.C.WAKE_MODE_LOCAL
        val network = androidx.media3.common.C.WAKE_MODE_NETWORK
        assertEquals(local, PlaybackPresentation.wakeMode("content://media/external/audio/media/1"))
        assertEquals(local, PlaybackPresentation.wakeMode(null))
        assertEquals(network, PlaybackPresentation.wakeMode("navidrome://song"))
        assertEquals(network, PlaybackPresentation.wakeMode("smb://1/a.flac"))
        assertEquals(network, PlaybackPresentation.wakeMode("webdav://1/a.flac"))
    }

    @Test
    fun onlyHeldScreensGetTenProgressUpdatesPerSecond() {
        assertEquals(100L, progressTickMs(observed = true, playing = true, fast = true))
        assertEquals(250L, progressTickMs(observed = true, playing = true, fast = false))
        assertEquals(1_000L, progressTickMs(observed = true, playing = false, fast = true))
        assertEquals(5_000L, progressTickMs(observed = false, playing = true, fast = true))
    }

    @Test
    fun sourceAndTransportLabelsStayConcise() {
        assertEquals("Navidrome", PlaybackPresentation.sourceLabel("navidrome", "navidrome://42"))
        assertEquals("Đang tải dữ liệu", PlaybackPresentation.transportLabel("navidrome", "navidrome://42", buffering = true))
        assertEquals("Phát từ thiết bị", PlaybackPresentation.transportLabel("local", "content://media/song", buffering = false))
    }
}
