package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class QueueRestoreDatabaseTest {
    @Test fun restoresLargeQueueUsingActualRoomQuery() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val tracks = (0..1_000).map { TrackEntity(sourceId = 1, uri = "test://$it", title = "Track $it") }
            database.trackDao().upsertAll(tracks)
            val requested = tracks.map { it.uri }.reversed() + listOf("test://missing", "test://0")
            var reads = 0
            val restored = loadQueueTracks(requested) { ids ->
                reads++
                database.trackDao().findByUris(ids)
            }
            assertEquals(requested.filterNot { it == "test://missing" }, restored.map { it.uri })
            assertEquals(3, reads)
        } finally {
            database.close()
        }
    }
}
