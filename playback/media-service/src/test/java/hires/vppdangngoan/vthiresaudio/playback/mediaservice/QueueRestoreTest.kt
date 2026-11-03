package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class QueueRestoreTest {
    @Test fun positionSavedByTheServiceFollowsItsSongThroughQueueChanges() {
        val ids = listOf("a", "b", "c")
        assertEquals(1 to 5_000L, resolveSavedPosition(ids, SavedPosition("b", 1, 5_000), 0, 9))
        assertEquals(2 to 5_000L, resolveSavedPosition(ids, SavedPosition("c", 0, 5_000), 0, 9))
        assertEquals(1 to 0L, resolveSavedPosition(ids, SavedPosition("gone", 2, 5_000), 1, 9))
        assertEquals(1 to 9L, resolveSavedPosition(ids, null, 1, 9))
    }

    @Test fun largeQueueUsesBoundedBulkLookups() = runBlocking {
        val tracks = (0..1_000).associate { index ->
            val uri = "test://$index"
            uri to TrackEntity(sourceId = 1, uri = uri, title = "$index")
        }
        val lookups = mutableListOf<List<String>>()
        val restored = loadQueueTracks(tracks.keys.toList()) { ids ->
            lookups += ids
            ids.mapNotNull(tracks::get).reversed()
        }
        assertEquals(tracks.keys.toList(), restored.map { it.uri })
        assertTrue("Restoring 1001 tracks must use bulk reads, not 1001 database queries: ${lookups.size}", lookups.size <= 3)
        assertTrue("Each read must fit older SQLite bind limits", lookups.all { it.size <= 999 })
    }

    @Test fun lookupOrderingDoesNotChangeQueueAndDuplicatesSurvive() = runBlocking {
        val tracks = listOf("a", "b", "c").associateWith { TrackEntity(sourceId = 1, uri = it, title = it) }
        val restored = loadQueueTracks(listOf("c", "a", "missing", "c", "b")) { ids ->
            ids.mapNotNull(tracks::get).reversed()
        }
        assertEquals(listOf("c", "a", "c", "b"), restored.map { it.uri })
    }

    @Test fun emptyQueueDoesNotQueryDatabase() = runBlocking {
        val restored = loadQueueTracks(emptyList()) { error("No query expected for an empty queue") }
        assertTrue(restored.isEmpty())
    }
}
