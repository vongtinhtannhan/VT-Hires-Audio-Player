package hires.vppdangngoan.vthiresaudio.source.navidrome

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cancellation closes the socket even while a response body is being copied. */
suspend fun <T> Call.useCancellable(block: (Response) -> T): T {
    val finished = CompletableDeferred<Unit>()
    try { return suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    try { enqueue(object : Callback {
        override fun onFailure(call: Call, error: IOException) {
            finished.complete(Unit)
            if (continuation.isActive) continuation.resumeWithException(error)
        }
        override fun onResponse(call: Call, response: Response) {
            try {
                val result = response.use { block(it) }
                if (continuation.isActive) continuation.resume(result)
            } catch (error: Exception) { if (continuation.isActive) continuation.resumeWithException(error) }
            finally { finished.complete(Unit) }
        }
    }) } catch (error: Exception) {
        finished.complete(Unit)
        if (continuation.isActive) continuation.resumeWithException(error)
    }
    } } finally { withContext(NonCancellable) { finished.await() } }
}
