package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.paging.PagingSource
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SongSortTest {
    private lateinit var db: MusicDatabase

    @Before fun songs() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        val an = db.libraryDao().upsertArtist(ArtistEntity(name = "Ân"))
        val zed = db.libraryDao().upsertArtist(ArtistEntity(name = "Zed"))
        fun song(title: String, artist: Long?, added: Long, plays: Int, ms: Long?, quality: String, rate: Int) =
            TrackEntity(sourceId = 1, uri = title, title = title, artistId = artist, dateAdded = added, playCount = plays, durationMs = ms, qualityCategory = quality, sampleRate = rate)
        db.trackDao().upsertAll(listOf(
            song("a", zed, 10, 0, 200, "Lossy", 44_100),
            song("b", an, 30, 5, null, "Hires", 96_000),
            song("c", null, 20, 9, 300, "Lossless", 44_100),
            song("d", an, 40, 0, 100, "Hires", 192_000),
        ))
    }

    @After fun close() = db.close()

    private suspend fun page(sort: SongSort): List<String> {
        val source = db.trackDao().pagingSortedSongs(sort, "all", "all", "")
        val result = source.load(PagingSource.LoadParams.Refresh(null, 50, false)) as PagingSource.LoadResult.Page
        return result.data.map { it.title }
    }

    @Test fun everyOrderShowsTheExpectedSongFirst() = runBlocking {
        assertEquals(listOf("a", "b", "c", "d"), page(SongSort.TITLE))
        assertEquals(listOf("d", "b", "c", "a"), page(SongSort.ADDED))
        assertEquals(listOf("c", "b", "a", "d"), page(SongSort.PLAYED))
        assertEquals("songs without an artist come last", listOf("b", "d", "a", "c"), page(SongSort.ARTIST))
        assertEquals("unknown length comes last", listOf("c", "a", "d", "b"), page(SongSort.DURATION))
        assertEquals(listOf("d", "b", "c", "a"), page(SongSort.QUALITY))
    }

    @Test fun theQueueFollowsTheListOnScreen() = runBlocking {
        SongSort.entries.forEach { sort ->
            assertEquals(sort.name, page(sort), db.trackDao().sortedQueueSnapshot(sort, "all", "all", "").map { it.title })
        }
    }

    @Test fun anUnknownStoredOrderFallsBackToTitles() {
        assertEquals(SongSort.TITLE, SongSort.from("nonsense"))
        assertEquals(SongSort.TITLE, SongSort.from(null))
        SongSort.entries.forEach { assertEquals(it, SongSort.from(it.key)) }
    }

    @Test fun manySongsAreAddedToAPlaylistInOrderWithoutDuplicates() = runBlocking {
        val ids = listOf("c", "a", "b").map { db.trackDao().findByUri(it)!!.id }
        val playlist = db.playlistDao().createWithTracks("P", listOf(ids[1]))
        assertEquals(2, db.playlistDao().appendTracks(playlist, ids))
        assertEquals(listOf(ids[1], ids[0], ids[2]), db.playlistDao().trackIds(playlist))
        assertEquals(0, db.playlistDao().appendTracks(playlist, ids))
    }

    @Test fun manySongsBecomeFavouritesAtOnce() = runBlocking {
        val ids = listOf("a", "b").map { db.trackDao().findByUri(it)!!.id }
        db.trackDao().setFavorites(ids, true)
        assertEquals(setOf("a", "b"), db.trackDao().tracksInOrder(db.trackDao().filteredIds(SongSort.TITLE, "all", "all", "")).filter { it.isFavorite }.map { it.title }.toSet())
    }

    @Test fun selectedSongsComeBackInTheOrderTheyWereChosen() = runBlocking {
        val ids = listOf("d", "a", "c").map { db.trackDao().findByUri(it)!!.id }
        assertEquals(listOf("d", "a", "c"), db.trackDao().tracksInOrder(ids + 999L).map { it.title })
    }
}
