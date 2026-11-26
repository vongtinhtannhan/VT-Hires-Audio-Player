package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class RecentAlbumsQueryTest {
    @Test fun indexedRecentAlbumsMatchTheFullGrouping() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val albums = (0 until 6).map { db.libraryDao().insertAlbum(AlbumEntity(title = "Album $it")) }
            val random = java.util.Random(7)
            db.trackDao().upsertAll((0 until 300).map { index ->
                TrackEntity(sourceId = 1, uri = "t$index", title = "T$index", albumId = albums[random.nextInt(albums.size)],
                    dateAdded = random.nextInt(1_000_000).toLong(), artworkId = if (index % 3 == 0) null else index.toLong())
            })
            for (limit in listOf(1, 3, 6, 10)) {
                assertEquals("limit $limit", db.libraryDao().getRecentlyAddedAlbumsFull(limit), db.libraryDao().getRecentlyAddedAlbums(limit))
            }
        } finally { db.close() }
    }

    @Test fun manyTracksOfOneAlbumFallBackToTheFullGrouping() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val big = db.libraryDao().insertAlbum(AlbumEntity(title = "Big"))
            val old = db.libraryDao().insertAlbum(AlbumEntity(title = "Old"))
            // The newest 2 × 50 tracks all belong to one album; the second album is only found by grouping everything.
            db.trackDao().upsertAll((0 until 120).map { TrackEntity(sourceId = 1, uri = "b$it", title = "B$it", albumId = big, dateAdded = 1_000L + it) } +
                TrackEntity(sourceId = 1, uri = "o", title = "O", albumId = old, dateAdded = 1L))
            assertEquals(listOf(big, old), db.libraryDao().getRecentlyAddedAlbums(2).map { it.id })
        } finally { db.close() }
    }
}
