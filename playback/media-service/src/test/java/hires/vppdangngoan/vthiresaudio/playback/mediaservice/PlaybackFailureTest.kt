package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import jcifs.smb.NtStatus
import jcifs.smb.SmbException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class PlaybackFailureTest {
    // Media3 reports every source problem with this same message; only code and cause differ.
    private fun sourceError(code: Int, cause: Throwable? = null) = PlaybackException("Source error", cause, code)

    private fun http(status: Int) = sourceError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        HttpDataSource.InvalidResponseCodeException(status, null, null, emptyMap(), DataSpec(Uri.parse("https://nas/rest/stream?t=secret")), ByteArray(0)))

    /** What a MediaController receives: Media3 rebuilds the exception from a Bundle. */
    private fun PlaybackException.acrossSession() = PlaybackException.fromBundle(toBundle())

    @Test fun httpStatusDecidesTheKindOnBothSidesOfTheSession() {
        mapOf(401 to PlaybackFailure.AUTH, 403 to PlaybackFailure.AUTH, 404 to PlaybackFailure.NOT_FOUND,
            410 to PlaybackFailure.NOT_FOUND, 500 to PlaybackFailure.SERVER, 503 to PlaybackFailure.SERVER).forEach { (status, kind) ->
            assertEquals("HTTP $status", kind, PlaybackFailure.of(http(status)))
            assertEquals("HTTP $status in the app", kind, PlaybackFailure.of(http(status).acrossSession()))
        }
    }

    @Test fun causeExplainsAnUnspecifiedReadError() {
        fun of(cause: Throwable) = PlaybackFailure.of(sourceError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, cause))
        assertEquals(PlaybackFailure.TIMEOUT, of(java.net.SocketTimeoutException("timeout")))
        assertEquals(PlaybackFailure.NETWORK, of(java.net.UnknownHostException("nas")))
        assertEquals(PlaybackFailure.NETWORK, of(java.net.ConnectException("refused")))
        assertEquals(PlaybackFailure.PERMISSION, of(IOException("Unexpected SecurityException", SecurityException("denied"))))
        assertEquals(PlaybackFailure.NOT_FOUND, of(java.io.FileNotFoundException("gone")))
        assertEquals(PlaybackFailure.OTHER, of(IOException("something else")))
    }

    @Test fun errorCodeAloneIsEnough() {
        fun of(code: Int) = PlaybackFailure.of(sourceError(code))
        assertEquals(PlaybackFailure.NOT_FOUND, of(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertEquals(PlaybackFailure.PERMISSION, of(PlaybackException.ERROR_CODE_IO_NO_PERMISSION))
        assertEquals(PlaybackFailure.NETWORK, of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(PlaybackFailure.TIMEOUT, of(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertEquals(PlaybackFailure.UNSUPPORTED, of(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertEquals(PlaybackFailure.UNSUPPORTED, of(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertEquals(PlaybackFailure.OUTPUT, of(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED))
    }

    @Test fun smbStatusBecomesAnErrorCodeThatSurvivesTheSession() {
        fun of(status: Int) = smbErrorCode(SmbException(status, false))
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, of(NtStatus.NT_STATUS_OBJECT_NAME_NOT_FOUND))
        assertEquals(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, of(NtStatus.NT_STATUS_OBJECT_PATH_NOT_FOUND))
        assertEquals(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, of(NtStatus.NT_STATUS_ACCESS_DENIED))
        assertEquals(PlaybackException.ERROR_CODE_IO_NO_PERMISSION, of(NtStatus.NT_STATUS_LOGON_FAILURE))
        assertEquals(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            smbErrorCode(SmbException("Failed to connect", java.net.ConnectException("refused"))))
        assertEquals(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            smbErrorCode(SmbException("Timeout", java.net.SocketTimeoutException("timeout"))))
    }

    @Test fun messagesSayWhatToDoAndNeverLeakTheStreamUrl() {
        assertEquals("Không tìm thấy tệp nhạc trên nguồn đã chọn.", PlaybackPresentation.friendlyError(http(404), "navidrome://42"))
        assertTrue(PlaybackPresentation.friendlyError(http(401), "navidrome://42").contains("đăng nhập"))
        val unknown = PlaybackPresentation.friendlyError(sourceError(PlaybackException.ERROR_CODE_IO_UNSPECIFIED, IOException("https://nas?t=secret")), "webdav://1/a")
        assertFalse(unknown, unknown.contains("secret"))
        assertFalse(unknown, unknown.contains("Source error"))
    }

    @Test fun remoteAccessDeniedDoesNotAskForTheAndroidPermission() {
        val denied = sourceError(PlaybackException.ERROR_CODE_IO_NO_PERMISSION)
        assertTrue(PlaybackPresentation.friendlyError(denied, "content://media/1").contains("quyền Âm thanh"))
        assertTrue(PlaybackPresentation.friendlyError(denied, "smb://1/a.flac").contains("SMB"))
    }
}
