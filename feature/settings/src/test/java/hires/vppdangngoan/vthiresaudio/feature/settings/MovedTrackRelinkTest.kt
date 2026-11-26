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
class MovedTrackRelinkTest {
    private fun track(uri: String, title: String, size: Long, generation: Long, duration: Long = 200_000) =
        TrackEntity(sourceId = 1, uri = uri, title = title, fileSize = size, durationMs = duration, scanGeneration = generation)

    @Test fun movedFileKeepsHistoryPlaylistAndFavourite() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val dao = db.trackDao()
            val oldId = dao.upsert(track("smb://1/Old/song.flac", "Song", 1234, generation = 1))
            dao.setFavorite(oldId, true, 42)
            dao.recordPlay(oldId, 99)
            db.playbackHistoryDao().insert(PlaybackHistoryEntity(trackId = oldId, playedAt = 99))
            val playlist = db.playlistDao().createWithTracks("P", listOf(oldId))
            val known = setOf("smb://1/Old/song.flac")

            // Rescan: the file now lives in another folder.
            val newId = dao.upsert(track("smb://1/New/song.flac", "Song", 1234, generation = 2))
            dao.recordSeenBatch(listOf(ScanSeenEntity(1, "smb://1/New/song.flac", 2)))
            assertEquals(1, dao.relinkMovedTracks(1, 2, known))
            dao.deleteNotSeen(1, 2)
            db.musicSourceDao().cleanupOrphans()

            val moved = requireNotNull(dao.findById(newId))
            assertTrue(moved.isFavorite)
            assertEquals(1, moved.playCount)
            assertEquals(1, db.maintenanceDao().historyCount())
            assertEquals(listOf(newId), db.playlistDao().trackIds(playlist))
            assertNull(dao.findById(oldId))
        } finally { db.close() }
    }

    @Test fun ambiguousOrDifferentFilesAreNotRelinked() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val dao = db.trackDao()
            dao.upsert(track("a/1.flac", "Same", 10, generation = 1))
            dao.upsert(track("a/2.flac", "Other", 20, generation = 1))
            // Two new copies with the same size and title: which one is the moved file is unknown.
            dao.upsert(track("b/1.flac", "Same", 10, generation = 2))
            dao.upsert(track("c/1.flac", "Same", 10, generation = 2))
            // Same title, different size: a different file.
            dao.upsert(track("b/2.flac", "Other", 21, generation = 2))
            dao.recordSeenBatch(listOf("b/1.flac", "c/1.flac", "b/2.flac").map { ScanSeenEntity(1, it, 2) })
            assertEquals(0, dao.relinkMovedTracks(1, 2, setOf("a/1.flac", "a/2.flac")))
        } finally { db.close() }
    }
}
