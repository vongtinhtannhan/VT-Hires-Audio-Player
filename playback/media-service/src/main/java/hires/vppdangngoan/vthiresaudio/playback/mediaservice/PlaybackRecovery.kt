package hires.vppdangngoan.vthiresaudio.playback.mediaservice

/**
 * Decides what to do when a song fails, so one bad file or a network switch does not end the
 * session. Holds counters only; [PlaybackService] carries the decision out on the player's thread.
 */
internal class PlaybackRecovery {
    sealed interface Action {
        data class Retry(val delayMs: Long) : Action
        object WaitForNetwork : Action
        object Skip : Action
        object Stop : Action
    }

    private var retryUri: String? = null
    private var retries = 0
    private var skipsInARow = 0
    private var waitingSinceMs: Long? = null

    fun onError(uri: String, failure: PlaybackFailure, wantsToPlay: Boolean, online: Boolean, hasNext: Boolean): Action {
        if (!wantsToPlay) return Action.Stop
        when (failure) {
            // Every other song would fail the same way.
            PlaybackFailure.AUTH, PlaybackFailure.OUTPUT -> return Action.Stop
            PlaybackFailure.TIMEOUT, PlaybackFailure.NETWORK, PlaybackFailure.SERVER, PlaybackFailure.OTHER -> if (isRemote(uri)) {
                if (!online) return Action.WaitForNetwork
                if (uri != retryUri) { retryUri = uri; retries = 0 }
                if (retries < RETRY_DELAYS_MS.size) return Action.Retry(RETRY_DELAYS_MS[retries++])
                // An unreachable server does not become reachable for the next song: keep the place.
                if (failure == PlaybackFailure.TIMEOUT || failure == PlaybackFailure.NETWORK) return Action.WaitForNetwork
            }
            else -> Unit
        }
        if (!hasNext || skipsInARow >= MAX_SKIPS_IN_A_ROW) return Action.Stop
        skipsInARow++
        return Action.Skip
    }

    /** The current song has really been playing for a while. */
    fun onStablePlayback() { retries = 0; skipsInARow = 0 }

    /** Play, next or previous pressed by the user starts over. */
    fun onUserRequest() = onStablePlayback()

    fun waitForNetwork(nowMs: Long) { waitingSinceMs = nowMs }

    /** True once, when a network arrives while a song still waits for it. */
    fun takeNetworkWait(nowMs: Long): Boolean {
        val since = waitingSinceMs ?: return false
        waitingSinceMs = null
        retries = 0
        return nowMs - since <= MAX_WAIT_MS
    }

    private fun isRemote(uri: String) = REMOTE_SCHEMES.any { uri.startsWith(it, ignoreCase = true) }

    companion object {
        const val STABLE_PLAYBACK_MS = 10_000L
        private const val MAX_SKIPS_IN_A_ROW = 5
        private const val MAX_WAIT_MS = 10 * 60_000L
        private val RETRY_DELAYS_MS = longArrayOf(750L, 3_000L)
        private val REMOTE_SCHEMES = listOf("navidrome://", "smb://", "webdav://", "http://", "https://")
    }
}
