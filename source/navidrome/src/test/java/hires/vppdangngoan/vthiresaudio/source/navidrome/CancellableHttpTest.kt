package hires.vppdangngoan.vthiresaudio.source.navidrome

import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class CancellableHttpTest {
    @Test fun cancellationWaitsForBodyCopyCleanupBeforeWriterReturns() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val released = CountDownLatch(1)
        val cleaned = AtomicBoolean(false)
        val request = Request.Builder().url("https://nas/song").build()
        val call = object : Call {
            private var cancelled = false
            override fun request() = request
            override fun execute(): Response = error("Not synchronous")
            override fun enqueue(callback: Callback) {
                Thread {
                    callback.onResponse(this, Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                        .code(200).message("OK").body("body".toResponseBody()).build())
                }.apply { isDaemon = true; start() }
            }
            override fun cancel() { cancelled = true; released.countDown() }
            override fun isExecuted() = true
            override fun isCanceled() = cancelled
            override fun timeout() = Timeout.NONE
            override fun clone(): Call = error("Not cloned")
        }
        val worker = launch(Dispatchers.Default) {
            call.useCancellable {
                entered.complete(Unit)
                check(released.await(5, TimeUnit.SECONDS))
                Thread.sleep(30) // cleanup must finish before cancellation returns
                cleaned.set(true)
            }
        }
        withTimeout(5000) { entered.await() }
        worker.cancelAndJoin()
        assertTrue(call.isCanceled())
        assertTrue(cleaned.get())
    }
}
