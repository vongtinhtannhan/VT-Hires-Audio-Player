package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SameTitleAlbumTest {
    @Test fun scannersPutSameTitleAlbumsOfDifferentArtistsTogether() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val a = db.libraryDao().upsertArtist(ArtistEntity(name = "Ca sĩ A"))
            val b = db.libraryDao().upsertArtist(ArtistEntity(name = "Ca sĩ B"))
            val first = db.libraryDao().upsertAlbum(AlbumEntity(title = "Tuyển tập", artistId = a, year = 2020))
            val second = db.libraryDao().upsertAlbum(AlbumEntity(title = "Tuyển tập", artistId = b))
            val other = db.libraryDao().upsertAlbum(AlbumEntity(title = "Khác", artistId = a))
            assertEquals(first, second)
            assertNotEquals(first, other)
        } finally { db.close() }
    }

    @Test fun migrationMergesExistingDuplicates() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            // Rows as the old rule (title + artist) created them.
            val one = db.libraryDao().insertAlbum(AlbumEntity(title = "Tuyển tập", artistId = 1))
            val two = db.libraryDao().insertAlbum(AlbumEntity(title = "Tuyển tập", artistId = 2, year = 2019))
            val other = db.libraryDao().insertAlbum(AlbumEntity(title = "Khác", artistId = 1))
            db.trackDao().upsertAll(listOf(
                TrackEntity(sourceId = 1, uri = "x", title = "X", albumId = one, albumArtist = "A"),
                TrackEntity(sourceId = 1, uri = "y", title = "Y", albumId = two, albumArtist = "B"),
                TrackEntity(sourceId = 1, uri = "z", title = "Z", albumId = other),
            ))
            mergeSameTitleAlbums(db.openHelper.writableDatabase)
            assertEquals(one, db.trackDao().findByUri("y")!!.albumId)
            assertEquals(other, db.trackDao().findByUri("z")!!.albumId)
            assertNull(db.trackDao().findAlbumById(two))
            assertEquals(2019, db.trackDao().findAlbumById(one)!!.year)
            assertEquals(2, db.trackDao().observeByAlbum(one).first().size)
        } finally { db.close() }
    }
}
