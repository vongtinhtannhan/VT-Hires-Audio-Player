package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPresentationTest {
    @Test
    fun webDavTimeoutExplainsTheRecoverableFailure() {
        val message = PlaybackPresentation.friendlyError("Socket timed out", "webdav://music.example/library/song.flac")

        assertTrue(message.contains("WebDAV"))
        assertTrue(message.contains("kiểm tra kết nối"))
    }

    @Test
    fun localPermissionFailureExplainsHowToRecover() {
        assertEquals(
            "Không thể đọc tệp nhạc. Hãy cấp lại quyền Âm thanh.",
            PlaybackPresentation.friendlyError("SecurityException: permission denied", "content://media/song"),
        )
    }

    @Test
    fun sourceAndTransportLabelsStayConcise() {
        assertEquals("Navidrome", PlaybackPresentation.sourceLabel("navidrome", "navidrome://42"))
        assertEquals("Đang tải dữ liệu", PlaybackPresentation.transportLabel("navidrome", "navidrome://42", buffering = true))
        assertEquals("Phát từ thiết bị", PlaybackPresentation.transportLabel("local", "content://media/song", buffering = false))
    }

    @Test
    fun retriesOnlyTransientRemoteFailures() {
        assertTrue(PlaybackPresentation.shouldRetry("webdav://1/song.flac", "Socket timed out"))
        assertTrue(!PlaybackPresentation.shouldRetry("content://media/song", "Socket timed out"))
        assertTrue(!PlaybackPresentation.shouldRetry("navidrome://42", "HTTP 404 not found"))
    }
}
