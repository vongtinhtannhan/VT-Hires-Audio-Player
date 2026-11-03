package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.media3.common.MediaItem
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
class SessionItemsTest {
    @Test fun fillsLocalAndRemoteMediaIdsWithoutTrustingCallerUriAndPreservesDuplicates() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val ids = listOf("content://media/external/audio/media/1", "navidrome://account/song", "smb://1/song", "webdav://2/song")
            db.trackDao().upsertAll(ids.mapIndexed { index, id -> TrackEntity(sourceId = 1, uri = id, title = "Song $index") })
            val result = resolveLibraryMediaItems(db, (ids + ids.first()).map { MediaItem.Builder().setMediaId(it).build() })
            assertEquals(ids + ids.first(), result.map { it.localConfiguration!!.uri.toString() })
            assertEquals("Song 0", result.first().mediaMetadata.title.toString())
            assertNotEquals(result.first().mediaMetadata.extras!!.getString(QUEUE_ENTRY_ID), result.last().mediaMetadata.extras!!.getString(QUEUE_ENTRY_ID))
            db.libraryExclusionDao().excludeTrack(db.trackDao().findByUri(ids.first())!!)
            try { resolveLibraryMediaItems(db, listOf(MediaItem.Builder().setMediaId(ids.first()).build())); fail("Excluded song accepted") }
            catch (_: IllegalArgumentException) { }
        } finally { db.close() }
    }
}
