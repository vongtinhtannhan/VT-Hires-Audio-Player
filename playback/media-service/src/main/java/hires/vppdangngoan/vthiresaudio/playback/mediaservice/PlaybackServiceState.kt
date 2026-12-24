package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One owner for history IDs. Events contain snapshots and are drained after service teardown. */
internal class PlaybackHistoryWriter(
    private val store: Store,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onError: (Throwable) -> Unit = {},
) {
    interface Store {
        suspend fun begin(uri: String, playedAt: Long, positionMs: Long, output: String?): Long?
        suspend fun progress(id: Long, positionMs: Long, completed: Boolean)
    }
    private sealed interface Event {
        data class Begin(val token: Long, val uri: String, val at: Long, val position: Long, val output: String?) : Event
        data class Progress(val token: Long, val position: Long, val completed: Boolean, val finish: Boolean) : Event
    }
    private val events = Channel<Event>(Channel.UNLIMITED)
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val worker = scope.launch {
        var activeToken: Long? = null
        var activeId: Long? = null
        try {
            for (event in events) {
                try {
                    when (event) {
                        is Event.Begin -> {
                            activeToken = event.token
                            activeId = null
                            activeId = store.begin(event.uri, event.at, event.position, event.output)
                        }
                        is Event.Progress -> if (event.token == activeToken) {
                            activeId?.let { store.progress(it, event.position, event.completed) }
                            if (event.finish) { activeId = null; activeToken = null }
                        }
                    }
                } catch (error: Exception) { onError(error) }
            }
        } finally { scope.cancel() }
    }

    fun begin(token: Long, uri: String, playedAt: Long, positionMs: Long, output: String?) {
        events.trySend(Event.Begin(token, uri, playedAt, positionMs, output))
    }
    fun progress(token: Long, positionMs: Long, completed: Boolean = false, finish: Boolean = false) {
        events.trySend(Event.Progress(token, positionMs, completed, finish))
    }
    /** Closing the mailbox preserves queued final writes without blocking the main thread. */
    fun close() { events.close() }
    suspend fun awaitClosed() { worker.join() }
}

/** Main-thread request ownership, with a volatile generation for early worker cancellation. */
internal class QueueRequestGate {
    @Volatile private var generation = 0L
    private var autoplay = false
    private var seeded = false
    fun begin(startPlayback: Boolean): Long { generation++; seeded = false; autoplay = startPlayback; return generation }
    fun invalidate() { generation++; seeded = false; autoplay = false }
    fun markSeeded(token: Long) { if (isCurrent(token)) seeded = true }
    fun shouldInvalidateForCommand(command: Int): Boolean {
        // Adding or removing items keeps the queue being built. Replacing it goes through onSetMediaItems.
        return command == androidx.media3.common.Player.COMMAND_STOP ||
            (!seeded && command in androidx.media3.common.Player.COMMAND_SEEK_TO_DEFAULT_POSITION..androidx.media3.common.Player.COMMAND_SEEK_FORWARD)
    }
    fun suppressAutoplay() { autoplay = false }
    fun allowAutoplay() { autoplay = true }
    fun isCurrent(token: Long): Boolean = token == generation
    fun shouldPlay(token: Long): Boolean = isCurrent(token) && autoplay
}

internal class SleepCompletionCounter {
    var remaining: Int = 0
        private set
    /** True when the song playing now is the last one, so the player can stop exactly at its end. */
    val endsWithCurrentSong: Boolean get() = remaining == 1
    fun arm(count: Int) { remaining = count.coerceAtLeast(0) }
    fun cancel() { remaining = 0 }
    fun completed(): Boolean {
        if (remaining == 0) return false
        remaining--
        return remaining == 0
    }
}
