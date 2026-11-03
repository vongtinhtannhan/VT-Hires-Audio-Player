package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.paging.PagingSource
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
class LibraryDataRegressionTest {
    @Test fun dailyHistoryCountsPlaysDistinctTracksAndCompletedWithinBounds() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val dao = db.playbackHistoryDao()
            val noon = 1_767_268_800_000L // 2026-01-01 12:00 UTC
            dao.insert(PlaybackHistoryEntity(trackId = 1, playedAt = noon, positionMs = 10_000, completed = true))
            dao.insert(PlaybackHistoryEntity(trackId = 1, playedAt = noon + 1, positionMs = 5_000))
            dao.insert(PlaybackHistoryEntity(trackId = 2, playedAt = noon + 2, positionMs = 15_000, completed = true))
            dao.insert(PlaybackHistoryEntity(trackId = 3, playedAt = noon + 3, positionMs = 99_000))
            val result = dao.observeDailyHistory(noon, noon + 3).first().single()
            assertEquals(3, result.plays)
            assertEquals(2, result.uniqueTracks)
            assertEquals(2, result.completed)
            assertEquals(30_000L, result.progressMs)
        } finally { db.close() }
    }

    @Test fun autoPlaylistSummariesMatchTheQualityValuesStoredByScanners() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val quality = hires.vppdangngoan.vthiresaudio.core.model.audioQuality("FLAC", 24, 96_000)
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "a", title = "A", qualityCategory = quality, artworkId = 7, isFavorite = true))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "b", title = "B", qualityCategory = quality, artworkId = 3))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "c", title = "C", qualityCategory = "Lossy"))
            val summaries = db.trackDao().observeAutoPlaylistSummaries().first().associateBy { it.groupKey }
            assertEquals(AutoPlaylistSummary("favorites", 1, 7), summaries["favorites"])
            assertEquals(AutoPlaylistSummary("Hires", 2, 3), summaries["Hires"])
            assertEquals(AutoPlaylistSummary("Lossy", 1, null), summaries["Lossy"])
            // The detail screen filters by this exact stored value.
            assertEquals(2, db.trackDao().observeByQuality("Hires").first().size)
        } finally { db.close() }
    }

    @Test fun cleanupRemovesRowsOfDeletedTracksFromStatistics() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val kept = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "kept", title = "Kept"))
            db.playbackHistoryDao().insert(PlaybackHistoryEntity(trackId = kept, playedAt = 1))
            db.playbackHistoryDao().insert(PlaybackHistoryEntity(trackId = kept + 100, playedAt = 2))
            db.playlistDao().addTrack(PlaylistTrackEntity(1, kept + 100, 0))
            db.lyricsTranslationDao().upsert(LyricsTranslationEntity(kept + 100, "vi", "text"))
            db.musicSourceDao().cleanupOrphans()
            assertEquals(1, db.maintenanceDao().historyCount())
            assertTrue(db.playlistDao().trackIds(1).isEmpty())
            assertEquals(0, db.maintenanceDao().translationCount())
        } finally { db.close() }
    }

    @Test fun literalSearchPagingCountAndPlaybackAgree() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Love \"Song\" 100%_", genre = "Jazz", year = 2026))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "other", title = "Different"))
            for (query in listOf("Lov", "\"", "%", "_", "Jazz", "2026", "absent")) {
                val page = db.trackDao().pagingSearch("all", query).load(PagingSource.LoadParams.Refresh(null, 100, false))
                assertTrue("Paging failed for $query: $page", page is PagingSource.LoadResult.Page)
                val items = (page as PagingSource.LoadResult.Page).data
                val count = db.trackDao().observeFilteredSongCount("all", "all", query).first()
                val playback = db.trackDao().getFilteredPlaybackPage("all", "all", query, 100, 0)
                assertEquals(query, count, items.size)
                assertEquals(query, playback.map { it.id }, items.map { it.id })
                assertEquals(query, if (query == "absent") 0 else 1, items.size)
            }
        } finally { db.close() }
    }

    @Test fun rescanRetainsLyricsAndUserStateAfterOrphanCleanup() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val lyricId = db.lyricsDao().upsert(LyricsEntity(uri = "song", content = "saved lyrics", updatedAt = 0))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Before", lyricsId = lyricId, isFavorite = true, playCount = 7))
            val previous = db.trackDao().findByUri("song")!!
            val scanned = TrackEntity(sourceId = 1, uri = "song", title = "Updated metadata")
            db.trackDao().upsert(scanned.preservingUserData(previous))
            db.musicSourceDao().cleanupOrphans()
            val updated = db.trackDao().findByUri("song")!!
            assertEquals(previous.id, updated.id)
            assertEquals(lyricId, updated.lyricsId)
            assertEquals(7, updated.playCount)
            assertTrue(updated.isFavorite)
            assertEquals("saved lyrics", db.maintenanceDao().lyricsBackup().single().content)
        } finally { db.close() }
    }

    @Test fun qualityMigrationRepairsRemoteRowsWithoutReplacingUserData() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "smb://1/song.flac", title = "Song", codec = "FLAC", bitDepth = 24,
                sampleRate = 96000, qualityCategory = "Unknown", isFavorite = true, playCount = 12))
            val before = db.trackDao().findByUri("smb://1/song.flac")!!
            MIGRATION_10_11.migrate(db.openHelper.writableDatabase)
            val after = db.trackDao().findByUri(before.uri)!!
            assertEquals("Hires", after.qualityCategory)
            assertEquals(before.id, after.id)
            assertTrue(after.isFavorite)
            assertEquals(12, after.playCount)
        } finally { db.close() }
    }
}
