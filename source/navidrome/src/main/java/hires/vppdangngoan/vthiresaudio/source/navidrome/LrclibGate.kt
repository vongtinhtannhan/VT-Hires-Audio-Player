package hires.vppdangngoan.vthiresaudio.source.navidrome

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.Request

/**
 * Paces every LRCLIB request of the app. LRCLIB answers HTTP 429 with `Retry-After` when one address
 * asks too fast; treating that as "no lyrics" made a bulk download skip almost the whole library.
 * Requests are spaced by an interval that doubles on each 429 and shrinks slowly while answers come
 * back, and a rate-limited request waits and is sent again.
 */
internal object LrclibGate {
    private const val USER_AGENT = "VTHiresAudioPlayer/1.0 (Android music player)"
    private const val MIN_INTERVAL_MS = 100L
    private const val MAX_INTERVAL_MS = 4_000L
    private const val MAX_ATTEMPTS = 6

    private val mutex = Mutex()
    private var nextSlotAt = 0L
    private var intervalMs = 250L

    /**
     * Body of a successful answer; null when LRCLIB answered that it has nothing (404, or 400 for a
     * query it does not accept). Throws [java.io.IOException] when it could not answer: network
     * trouble, a server error, or still rate-limited after every attempt.
     */
    suspend fun get(url: HttpUrl): String? {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        repeat(MAX_ATTEMPTS) {
            awaitSlot()
            val (code, body, retryAfter) = NavidromeHttp.client.newCall(request).useCancellable { response ->
                Triple(response.code, if (response.isSuccessful) response.body?.string() else null, response.header("Retry-After")?.trim()?.toLongOrNull())
            }
            if (code != 429) {
                answered()
                if (code >= 500) throw java.io.IOException("LRCLIB HTTP $code")
                return body
            }
            limited(retryAfter)
        }
        throw java.io.IOException("LRCLIB is rate limiting this network")
    }

    private suspend fun awaitSlot() {
        val wait = mutex.withLock {
            val now = android.os.SystemClock.elapsedRealtime()
            val slot = maxOf(now, nextSlotAt)
            nextSlotAt = slot + intervalMs
            slot - now
        }
        if (wait > 0) delay(wait)
    }

    // Recovers in a few dozen answers after a 429 instead of hundreds.
    private suspend fun answered() = mutex.withLock { intervalMs = maxOf(MIN_INTERVAL_MS, intervalMs * 9 / 10) }

    private suspend fun limited(retryAfterSeconds: Long?) = mutex.withLock {
        intervalMs = minOf(MAX_INTERVAL_MS, maxOf(intervalMs * 2, 500L))
        val pause = maxOf((retryAfterSeconds ?: 1L).coerceIn(1L, 60L) * 1_000L, intervalMs)
        nextSlotAt = maxOf(nextSlotAt, android.os.SystemClock.elapsedRealtime() + pause)
    }
}
