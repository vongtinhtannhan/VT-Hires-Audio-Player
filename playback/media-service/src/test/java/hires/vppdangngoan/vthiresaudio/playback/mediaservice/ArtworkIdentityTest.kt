package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class ArtworkIdentityTest {
    @Test fun queueCoverUpdatesWhenRepairLinksTrackAndWhenImageChanges() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        val updates = Channel<ArtworkEntity?>(Channel.UNLIMITED)
        var observer: Job? = null
        try {
            val trackId = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "test://queue-song", title = "Queue song"))
            observer = launch(Dispatchers.IO) {
                db.artworkDao().observeForTrack("test://queue-song").distinctUntilChanged().collect { updates.send(it) }
            }
            assertNull(withTimeout(5_000) { updates.receive() })
            val art = ArtworkEntity(uri = "artwork://queue-cover", mimeType = "image/jpeg", thumbnailPath = "/cover.jpg", data = ByteArray(3 * 1024 * 1024))
            val artId = db.artworkDao().upsert(art)
            db.trackDao().setArtworkId(trackId, artId)
            val linked = withTimeout(5_000) { updates.receive() }
            assertEquals("/cover.jpg", linked?.thumbnailPath)
            assertNull("Queue must not materialize legacy full-size image BLOBs", linked?.data)
            db.artworkDao().upsert(art.copy(thumbnailPath = "/repaired.jpg", updatedAt = 123L))
            assertEquals("/repaired.jpg", withTimeout(5_000) { updates.receive() }?.thumbnailPath)
        } finally {
            observer?.cancelAndJoin()
            updates.close()
            db.close()
        }
    }

    @Test fun sharedCoverKeepsItsIdAndBothTrackLinksAcrossRescans() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val art = ArtworkEntity(uri = "artwork://same-image", mimeType = "image/jpeg", thumbnailPath = "/first.jpg")
            val first = db.artworkDao().upsert(art)
            val track = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "test://one", title = "One", artworkId = first))
            val second = db.artworkDao().upsert(art.copy(thumbnailPath = "/updated.jpg", updatedAt = 123))
            assertEquals("Saving shared cover must preserve the earlier primary key", first, second)
            assertNotNull(db.artworkDao().findById(requireNotNull(db.trackDao().findByUri("test://one")).artworkId!!))
            assertEquals("/updated.jpg", db.artworkDao().findById(first)?.thumbnailPath)
            val ids = coroutineScope { (1..8).map { async(Dispatchers.IO) { db.artworkDao().upsert(art) } }.awaitAll() }
            assertEquals(setOf(first), ids.toSet())
            assertEquals(track, db.trackDao().findByUri("test://one")?.id)
        } finally { db.close() }
    }
}
