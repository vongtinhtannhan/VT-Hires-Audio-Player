package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Android Auto sends only the tapped song; the list it was tapped in becomes the queue. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class BrowsedListsTest {
    private fun inDatabase(block: suspend (MusicDatabase) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try { block(db) } finally { db.close() }
    }

    @Test fun songFiveOfAnAlbumIsFollowedBySongSix() = inDatabase { db ->
        val album = db.libraryDao().upsertAlbum(AlbumEntity(title = "Album"))
        db.trackDao().upsertAll((10 downTo 1).map { TrackEntity(sourceId = 1, uri = "a$it", title = "x", albumId = album, trackNumber = it) })
        val lists = BrowsedLists()
        val served = browsedTracks(db, "album:$album", 100, 0)
        lists.remember("car", "album:$album", 0, served.map { it.uri })
        val (tracks, index) = browsedQueue(db, lists.locate("car", "a5")!!, "a5")!!
        assertEquals("a5", tracks[index].uri)
        assertEquals("a6", tracks[index + 1].uri)
        assertEquals("previous works too", "a4", tracks[index - 1].uri)
        assertEquals(10, tracks.size)
    }

    @Test fun theLatestListHoldingTheSongWinsAndClientsAreSeparate() {
        val lists = BrowsedLists()
        lists.remember("car", "favorites", 0, listOf("a", "b"))
        lists.remember("car", "album:1", 0, listOf("a"))
        // A tab loaded afterwards without the song must not hide the list it was tapped in.
        lists.remember("car", "history", 0, listOf("z"))
        assertEquals("album:1", lists.locate("car", "a")!!.parentId)
        assertEquals("favorites", lists.locate("car", "b")!!.parentId)
        assertNull(lists.locate("watch", "a"))
    }

    @Test fun aSongFarDownALongListStillGetsItsNeighbours() = inDatabase { db ->
        db.trackDao().upsertAll((0 until 5_000).map { TrackEntity(sourceId = 1, uri = "s$it", title = "Song %05d".format(it)) })
        val lists = BrowsedLists()
        lists.remember("car", "songs", 4_500, browsedTracks(db, "songs", 100, 4_500).map { it.uri })
        val (tracks, index) = browsedQueue(db, lists.locate("car", "s4550")!!, "s4550")!!
        assertEquals("s4550", tracks[index].uri)
        assertEquals("s4551", tracks[index + 1].uri)
        assertTrue(tracks.size <= BROWSED_QUEUE_LIMIT)
    }

    @Test fun aSongThatLeftTheListIsNotGuessed() = inDatabase { db ->
        db.trackDao().upsertAll(listOf("a", "b").map { TrackEntity(sourceId = 1, uri = it, title = it, isFavorite = true) })
        val lists = BrowsedLists()
        lists.remember("car", "favorites", 0, listOf("a", "b"))
        db.trackDao().setFavorite(db.trackDao().findByUri("a")!!.id, false)
        assertNull(browsedQueue(db, lists.locate("car", "a")!!, "a"))
    }

    @Test fun searchResultsAreAListToo() = inDatabase { db ->
        db.trackDao().upsertAll(listOf("Mưa một", "Mưa hai", "Nắng").mapIndexed { i, t -> TrackEntity(sourceId = 1, uri = "$i", title = t) })
        assertEquals(listOf("1", "0"), browsedTracks(db, SEARCH_PARENT + "mua", 50, 0).map { it.uri })
    }
}
