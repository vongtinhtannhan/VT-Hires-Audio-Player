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

/** Ringtones and very short files already in the library are hidden by a scan, never deleted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SkippedSoundsTest {
    private fun inDatabase(block: suspend (MusicDatabase) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try { block(db) } finally { db.close() }
    }
    private suspend fun MusicDatabase.visible() = libraryDao().observeSongs().first().map { it.uri }

    @Test fun hidingKeepsTheRowAndTurningTheOptionOffShowsItAgain() = inDatabase { db ->
        db.trackDao().upsertAll(listOf("ring", "song").map { TrackEntity(sourceId = 1, uri = it, title = it, playCount = 3) })
        db.libraryExclusionDao().hideSkippedSounds(1, setOf("ring"))
        assertEquals(listOf("song"), db.visible())
        assertEquals(3, db.trackDao().findByUri("ring")!!.playCount)
        // A rescan of the hidden file must not bring it back.
        db.trackDao().upsertAll(listOf(TrackEntity(sourceId = 1, uri = "ring", title = "ring")), preserveUserData = true)
        assertEquals(listOf("song"), db.visible())
        db.libraryExclusionDao().hideSkippedSounds(1, emptySet())
        assertEquals(listOf("ring", "song"), db.visible())
    }

    @Test fun aSongTheUserRestoredStaysVisibleInLaterScans() = inDatabase { db ->
        db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "ring", title = "ring"))
        db.libraryExclusionDao().hideSkippedSounds(1, setOf("ring"))
        val rule = db.libraryExclusionDao().observeAll().first().single()
        db.libraryExclusionDao().allowAgain(rule)
        assertEquals(listOf("ring"), db.visible())
        assertTrue("a kept song is not an excluded item", db.libraryExclusionDao().observeAll().first().isEmpty())
        assertEquals(setOf("ring"), db.libraryExclusionDao().wantedUris(1).toSet())
        db.libraryExclusionDao().hideSkippedSounds(1, setOf("ring"))
        assertEquals(listOf("ring"), db.visible())
    }

    @Test fun favouritesAndPlaylistSongsAreNeverHiddenAsShort() = inDatabase { db ->
        db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "fav", title = "fav", isFavorite = true))
        val listed = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "listed", title = "listed"))
        db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "ring", title = "ring"))
        db.playlistDao().appendTrack(db.playlistDao().insert(PlaylistEntity(name = "P")), listed)
        db.libraryExclusionDao().hideSkippedSounds(1, setOf("fav", "listed", "ring"))
        assertEquals(listOf("fav", "listed"), db.visible())
    }

    @Test fun songsTheUserHidStayHiddenWhenTheOptionIsOff() = inDatabase { db ->
        val track = TrackEntity(sourceId = 1, uri = "mine", title = "mine")
        db.libraryExclusionDao().excludeTrack(track.copy(id = db.trackDao().upsert(track)))
        db.libraryExclusionDao().hideSkippedSounds(1, setOf("mine"))
        db.libraryExclusionDao().hideSkippedSounds(1, emptySet())
        assertTrue(db.visible().isEmpty())
    }
}
