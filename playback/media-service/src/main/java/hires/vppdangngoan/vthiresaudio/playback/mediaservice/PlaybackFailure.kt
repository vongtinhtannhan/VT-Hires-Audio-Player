package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import jcifs.smb.NtStatus
import jcifs.smb.SmbException
import java.io.FileNotFoundException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * What went wrong, read from the error code and the cause. The message is useless for this: Media3
 * gives every source problem the text "Source error".
 */
enum class PlaybackFailure {
    PERMISSION, AUTH, NOT_FOUND, TIMEOUT, NETWORK, SERVER, UNSUPPORTED, OUTPUT, OTHER;

    companion object {
        fun of(error: PlaybackException): PlaybackFailure = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> ofHttpStatus(httpStatus(error))
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> NOT_FOUND
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> PERMISSION
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> TIMEOUT
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> NETWORK
            // The decoder was taken by another app; the song itself is fine.
            PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> OUTPUT
            in 3000..4999 -> UNSUPPORTED
            in 5000..5999 -> OUTPUT
            else -> ofCause(error)
        }

        private fun causes(error: Throwable) = generateSequence(error.cause) { it.cause }.take(8)

        @OptIn(UnstableApi::class)
        private fun httpStatus(error: PlaybackException): Int? =
            causes(error).filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
                // A MediaController gets the cause rebuilt from its message ("Response code: 404").
                ?: error.cause?.message?.let { Regex("Response code: (\\d{3})").find(it)?.groupValues?.get(1)?.toIntOrNull() }

        private fun ofHttpStatus(status: Int?): PlaybackFailure = when (status) {
            401, 403 -> AUTH
            404, 410 -> NOT_FOUND
            else -> SERVER
        }

        private fun ofCause(error: PlaybackException): PlaybackFailure {
            causes(error).forEach { cause ->
                when {
                    cause is SocketTimeoutException -> return TIMEOUT
                    cause is UnknownHostException || cause is ConnectException || cause is NoRouteToHostException || cause is SocketException -> return NETWORK
                    cause is SecurityException || "SecurityException" in cause.message.orEmpty() -> return PERMISSION
                    cause is FileNotFoundException -> return NOT_FOUND
                }
            }
            return OTHER
        }
    }
}

/** Media3 error code for a jCIFS failure, so the reason reaches the app through the media session. */
internal fun smbErrorCode(error: Throwable): Int {
    when ((error as? SmbException)?.ntStatus) {
        NtStatus.NT_STATUS_OBJECT_NAME_NOT_FOUND, NtStatus.NT_STATUS_OBJECT_PATH_NOT_FOUND,
        NtStatus.NT_STATUS_NO_SUCH_FILE, NtStatus.NT_STATUS_NOT_FOUND, NtStatus.NT_STATUS_BAD_NETWORK_NAME ->
            return PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND
        NtStatus.NT_STATUS_ACCESS_DENIED, NtStatus.NT_STATUS_NETWORK_ACCESS_DENIED, NtStatus.NT_STATUS_LOGON_FAILURE,
        NtStatus.NT_STATUS_WRONG_PASSWORD, NtStatus.NT_STATUS_NO_SUCH_USER, NtStatus.NT_STATUS_PASSWORD_EXPIRED ->
            return PlaybackException.ERROR_CODE_IO_NO_PERMISSION
    }
    generateSequence(error) { it.cause }.take(8).forEach { cause ->
        when (cause) {
            is SocketTimeoutException -> return PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT
            is UnknownHostException, is SocketException -> return PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
        }
    }
    return PlaybackException.ERROR_CODE_IO_UNSPECIFIED
}
