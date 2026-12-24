package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.os.Bundle

/**
 * What the sleep timer waits for: a moment ([endsAtMs], on the elapsedRealtime clock) or a number
 * of songs. The service publishes it as session extras, so it is right after the app reopens.
 */
data class SleepTimerState(val endsAtMs: Long? = null, val songsLeft: Int? = null) {
    val active: Boolean get() = endsAtMs != null || songsLeft != null

    fun remainingMs(nowMs: Long): Long? = endsAtMs?.let { (it - nowMs).coerceAtLeast(0L) }

    fun toBundle(): Bundle = Bundle().apply {
        endsAtMs?.let { putLong(ENDS_AT, it) }
        songsLeft?.let { putInt(SONGS_LEFT, it) }
    }

    companion object {
        private const val ENDS_AT = "hires.vthiresaudio.sleep.ENDS_AT"
        private const val SONGS_LEFT = "hires.vthiresaudio.sleep.SONGS_LEFT"

        fun from(extras: Bundle): SleepTimerState = SleepTimerState(
            endsAtMs = if (extras.containsKey(ENDS_AT)) extras.getLong(ENDS_AT) else null,
            songsLeft = if (extras.containsKey(SONGS_LEFT)) extras.getInt(SONGS_LEFT) else null,
        )
    }
}

/** Volume over the last seconds before the timer stops the music. */
internal object SleepFade {
    const val DURATION_MS = 12_000L
    const val STEP_MS = 200L
    /** Never zero: the service takes a silent player for a fault and restores its volume. */
    private const val FLOOR = .02f

    /** Always 1 with USB Hi-Fi, whose output is blocked at any other volume. */
    fun factor(remainingMs: Long, usbHiFi: Boolean): Float =
        if (usbHiFi || remainingMs >= DURATION_MS) 1f
        else FLOOR + (1f - FLOOR) * remainingMs.coerceAtLeast(0L) / DURATION_MS
}
