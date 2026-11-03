package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class PlaybackServiceStateTest {
    @Test fun seekingAfterSeedDoesNotTruncateTheExpandingLibraryQueue() {
        val gate = QueueRequestGate()
        val token = gate.begin(true)
        assertTrue(gate.shouldInvalidateForCommand(androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
        gate.markSeeded(token)
        listOf(androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT,
            androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS).forEach { command ->
            if (gate.shouldInvalidateForCommand(command)) gate.invalidate()
        }
        assertTrue(gate.isCurrent(token))
        assertTrue(gate.shouldInvalidateForCommand(androidx.media3.common.Player.COMMAND_STOP))
        // Enqueuing while the queue expands must not truncate it; replacing it invalidates via onSetMediaItems.
        assertFalse(gate.shouldInvalidateForCommand(androidx.media3.common.Player.COMMAND_CHANGE_MEDIA_ITEMS))
        gate.begin(true)
        gate.markSeeded(token) // An old seed cannot change a new request.
        assertTrue(gate.shouldInvalidateForCommand(androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM))
    }
    @Test fun delayedInsertCannotTakeProgressFromNextTrackAndCloseDrainsFinalWrite() = runTest {
        val insertReady = CompletableDeferred<Unit>()
        val writes = mutableListOf<Triple<Long, Long, Boolean>>()
        val store = object : PlaybackHistoryWriter.Store {
            override suspend fun begin(uri: String, playedAt: Long, positionMs: Long, output: String?): Long {
                if (uri == "A") insertReady.await()
                return if (uri == "A") 11 else 22
            }
            override suspend fun progress(id: Long, positionMs: Long, completed: Boolean) {
                writes += Triple(id, positionMs, completed)
            }
        }
        val writer = PlaybackHistoryWriter(store, StandardTestDispatcher(testScheduler))
        writer.begin(1, "A", 100, 30_000, null)
        runCurrent()
        writer.progress(1, 42_000, completed = true, finish = true)
        writer.begin(2, "B", 200, 30_000, null)
        writer.progress(2, 31_123, finish = true)
        writer.close()
        runCurrent()
        assertTrue(writes.isEmpty())
        insertReady.complete(Unit)
        writer.awaitClosed()
        assertEquals(listOf(Triple(11L, 42_000L, true), Triple(22L, 31_123L, false)), writes)
        writer.progress(1, 999_999)
        runCurrent()
        assertEquals(2, writes.size)
    }

    @Test fun staleTokenNeverUpdatesCurrentHistory() = runTest {
        val writes = mutableListOf<Long>()
        val writer = PlaybackHistoryWriter(object : PlaybackHistoryWriter.Store {
            override suspend fun begin(uri: String, playedAt: Long, positionMs: Long, output: String?) = 22L
            override suspend fun progress(id: Long, positionMs: Long, completed: Boolean) { writes += positionMs }
        }, StandardTestDispatcher(testScheduler))
        writer.begin(2, "B", 0, 0, null)
        writer.progress(1, 999)
        writer.progress(2, 123, finish = true)
        writer.close()
        writer.awaitClosed()
        assertEquals(listOf(123L), writes)
    }

    @Test fun queueNewRequestAndClearRejectOlderResult() {
        val gate = QueueRequestGate()
        val first = gate.begin(true)
        val second = gate.begin(true)
        assertFalse(gate.isCurrent(first))
        assertTrue(gate.isCurrent(second))
        gate.invalidate()
        assertFalse(gate.isCurrent(second))
    }

    @Test fun pausePreservesPendingQueueAndDisablesItsAutoplay() {
        val gate = QueueRequestGate()
        val pending = gate.begin(true)
        gate.suppressAutoplay()
        assertTrue(gate.isCurrent(pending))
        assertFalse(gate.shouldPlay(pending))
        gate.allowAutoplay()
        assertTrue(gate.shouldPlay(pending))
        assertTrue(gate.shouldPlay(gate.begin(true)))
    }

    @Test fun sleepCountsEachCompletionIncludingRepeatedTrackAndQueueEnd() {
        val counter = SleepCompletionCounter()
        counter.arm(3)
        assertFalse(counter.completed()) // AUTO
        assertFalse(counter.completed()) // REPEAT of the same item
        assertTrue(counter.completed()) // final STATE_ENDED
        assertFalse(counter.completed())
        counter.arm(5)
        counter.cancel()
        assertFalse(counter.completed())
        assertEquals(0, counter.remaining)
    }
}
