package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** An attempt timing out is recoverable; cancellation of its owner is not. */
internal suspend fun <T : Any> retryPlaybackConnection(
    attempts: Int = 3,
    timeoutMs: Long = 15_000L,
    retryDelayMs: Long = 1_000L,
    discard: (T) -> Unit = {},
    connect: suspend () -> T,
): T {
    require(attempts > 0)
    var lastError: Exception? = null
    repeat(attempts) { attempt ->
        var acquired: T? = null
        try {
            val result = withTimeoutOrNull(timeoutMs) { connect().also { acquired = it } }
            if (result != null) return result
            acquired?.let(discard)
            lastError = IllegalStateException("Kết nối dịch vụ phát nhạc quá thời gian")
        } catch (cancelled: CancellationException) {
            acquired?.let(discard)
            throw cancelled
        } catch (error: Exception) {
            acquired?.let(discard)
            lastError = error
        }
        if (attempt + 1 < attempts) delay((attempt + 1) * retryDelayMs)
    }
    throw lastError ?: IllegalStateException("Không thể kết nối dịch vụ phát nhạc")
}
