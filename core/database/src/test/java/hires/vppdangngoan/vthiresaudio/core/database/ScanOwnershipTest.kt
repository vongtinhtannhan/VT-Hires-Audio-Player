package hires.vppdangngoan.vthiresaudio.core.database

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ScanOwnershipTest {
    @Test fun cleanupCannotOvertakeAnotherScansPendingRows() = runTest {
        val release = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val first = launch { LibraryMutationGate.scan {
            events += "artist-created"
            release.await()
            events += "track-linked"
        } }
        runCurrent()
        val second = launch { LibraryMutationGate.scan { events += "cleanup" } }
        runCurrent()
        assertEquals(listOf("artist-created"), events)
        release.complete(Unit)
        first.join(); second.join()
        assertEquals(listOf("artist-created", "track-linked", "cleanup"), events)
    }

    @Test fun cleanupWaitsForArtworkAndEditorWritersToo() = runTest {
        val releaseEditor = CompletableDeferred<Unit>()
        val editor = launch { LibraryMutationGate.write { releaseEditor.await() } }
        runCurrent()
        var cleaned = false
        LibraryMutationGate.write { LibraryMutationGate.afterWrites { cleaned = true } }
        assertFalse(cleaned)
        releaseEditor.complete(Unit)
        editor.join()
        assertTrue(cleaned)
    }

    @Test fun maintenanceDrainsBothRunningAndWaitingScans() = runTest {
        val release = CompletableDeferred<Unit>()
        val first = launch { LibraryMutationGate.scan { release.await() } }
        val second = launch { LibraryMutationGate.scan { fail("Waiting scan must be cancelled") } }
        runCurrent()
        LibraryMutationGate.maintain { assertTrue(first.isCompleted); assertTrue(second.isCompleted) }
        var entered = false
        LibraryMutationGate.scan { entered = true }
        assertTrue(entered)
    }
}
