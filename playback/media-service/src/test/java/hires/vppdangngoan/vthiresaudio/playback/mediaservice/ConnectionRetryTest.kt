package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ConnectionRetryTest {
    @Test fun timeoutRetriesAndLaterConnectionSucceeds() = runTest {
        var attempts = 0
        val result = retryPlaybackConnection(timeoutMs = 10, retryDelayMs = 1) {
            if (++attempts < 3) awaitCancellation()
            "connected"
        }
        assertEquals(3, attempts)
        assertEquals("connected", result)
    }

    @Test fun ownerCancellationDoesNotRetry() = runTest {
        var attempts = 0
        val job = launch {
            retryPlaybackConnection<String>(timeoutMs = 1_000, retryDelayMs = 1) {
                attempts++
                awaitCancellation()
            }
        }
        runCurrent()
        job.cancelAndJoin()
        assertEquals(1, attempts)
    }

    @Test fun exhaustedTimeoutIsReportedAsFailure() = runTest {
        var attempts = 0
        val failure = runCatching {
            retryPlaybackConnection<String>(timeoutMs = 10, retryDelayMs = 1) {
                attempts++
                awaitCancellation()
            }
        }.exceptionOrNull()
        assertEquals(3, attempts)
        assertTrue(failure is IllegalStateException)
    }
}
