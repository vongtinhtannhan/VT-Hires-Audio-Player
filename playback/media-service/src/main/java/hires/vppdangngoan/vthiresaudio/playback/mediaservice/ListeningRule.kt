package hires.vppdangngoan.vthiresaudio.playback.mediaservice

class ListeningRule {
    private val recorded = mutableSetOf<String>()

    fun reset(uri: String?) {
        uri?.let(recorded::remove)
    }

    fun shouldRecord(uri: String, positionMs: Long, durationMs: Long): Boolean {
        if (uri in recorded || durationMs <= 0) return false
        val threshold = minOf(30_000L, durationMs / 2)
        return positionMs >= threshold.also { if (positionMs >= it) recorded += uri }
    }
}
