package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.paging.PagingSource
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class LibraryPagingRegressionTest {
    private fun database() = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(), MusicDatabase::class.java,
    ).build()

    @Test fun sortKeyFoldsCaseAndVietnameseDiacritics() {
        assertEquals("anh duong", hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey("  Ánh   ĐƯỜNG "))
        assertEquals("", hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(null))
        // Precomposed and decomposed input give the same key.
        assertEquals(
            hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey("Việt"),
            hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(java.text.Normalizer.normalize("Việt", java.text.Normalizer.Form.NFD)),
        )
    }

    @Test fun vietnameseTitlesSortAndSearchWithoutDiacritics() = runBlocking {
        val db = database()
        try {
            db.trackDao().upsertAll(listOf("Zoo", "Ánh", "anh trăng", "Đêm", "Ba").mapIndexed { index, title ->
                TrackEntity(sourceId = 1, uri = "vi:$index", title = title, artistName = "Nghệ sĩ Việt")
            })
            val dao = db.trackDao()
            val ordered = dao.getFilteredPlaybackTracks("all", "all", "").map { it.title }
            assertEquals(listOf("Ánh", "anh trăng", "Ba", "Đêm", "Zoo"), ordered)
            assertEquals(listOf("Ánh", "anh trăng"), dao.getFilteredPlaybackTracks("all", "all", "anh").map { it.title })
            assertEquals(listOf("Đêm"), dao.getFilteredPlaybackTracks("all", "all", "DEM").map { it.title })
            assertEquals(5, dao.getFilteredPlaybackTracks("all", "all", "viet").size)
            val buckets = dao.observeFilteredLetterBuckets("all", "all", "").first()
            assertEquals(listOf("A" to 2, "B" to 1, "D" to 1, "Z" to 1), buckets.map { it.letter to it.count })
        } finally { db.close() }
    }

    @Test fun songOrderUsesTheSortIndexInsteadOfASort() {
        val db = database()
        try {
            val plan = buildString {
                db.openHelper.readableDatabase.query(
                    "EXPLAIN QUERY PLAN SELECT tracks.* FROM library_tracks AS tracks LEFT JOIN music_sources ON music_sources.id = tracks.sourceId " +
                        "WHERE (? = 'all' OR LOWER(music_sources.type) = LOWER(?)) AND (? = 'all' OR LOWER(tracks.qualityCategory) = LOWER(?)) " +
                        "AND (? = '' OR tracks.searchKey GLOB ?) ORDER BY tracks.titleSort, tracks.id LIMIT 100 OFFSET 5000",
                    arrayOf("all", "all", "all", "all", "", "*"),
                ).use { cursor -> while (cursor.moveToNext()) appendLine(cursor.getString(cursor.getColumnCount() - 1)) }
            }
            assertFalse("Full sort in plan:\n$plan", plan.contains("TEMP B-TREE"))
            assertTrue("Sort index not used:\n$plan", plan.contains("index_tracks_isExcluded_titleSort"))
        } finally { db.close() }
    }

    @Test fun placeholderJumpReachesRowsBeyondLoadedPages() = runBlocking {
        val db = database()
        try {
            db.trackDao().insertScannedTracks((0..1000).map {
                TrackEntity(sourceId = 1, uri = "song:$it", title = "Song %04d".format(it))
            })
            val source = db.trackDao().pagingFilteredSongs("all", "all", "")
            assertTrue(source.jumpingSupported)
            val result = source.load(PagingSource.LoadParams.Refresh(900, 100, true))
            assertTrue("Jump load failed: $result", result is PagingSource.LoadResult.Page)
            val page = result as PagingSource.LoadResult.Page
            assertEquals(900, page.itemsBefore)
            assertEquals(1, page.itemsAfter)
            assertEquals("song:900", page.data.first().uri)
            assertEquals("song:999", page.data.last().uri)
        } finally { db.close() }
    }

    @Test fun alphabetCountsGroupingPagingAndPlaybackShareFiltersAndOrdering() = runBlocking {
        val db = database()
        try {
            db.musicSourceDao().upsert(MusicSourceEntity(id = 1, name = "Local", type = "LOCAL", rootUri = "local"))
            db.musicSourceDao().upsert(MusicSourceEntity(id = 2, name = "Remote", type = "navidrome", rootUri = "remote"))
            val titles = listOf("!First", "alpha", "Alpha", "Beta", "Zebra", "Éclair", "中", "ĐƯỜNG yêu [100]?*")
            db.trackDao().insertScannedTracks(titles.mapIndexed { index, title ->
                TrackEntity(sourceId = 1, uri = "kept:$index", title = title, genre = "Jazz%_", year = 2026, qualityCategory = "Hires")
            } + listOf(
                TrackEntity(sourceId = 2, uri = "remote", title = "A remote", genre = "Jazz%_", qualityCategory = "Hires"),
                TrackEntity(sourceId = 1, uri = "lossy", title = "A lossy", genre = "Jazz%_", qualityCategory = "Lossy"),
                TrackEntity(sourceId = 1, uri = "excluded", title = "A hidden", genre = "Jazz%_", qualityCategory = "Hires", isExcluded = true),
            ))
            for (query in listOf("", "%_", "2026", "alpha", "đường", "[100]?*", "absent")) {
                val dao = db.trackDao()
                val playback = dao.getFilteredPlaybackPage("local", "hires", query, 500, 0)
                assertEquals(playback, dao.getFilteredPlaybackTracks("local", "hires", query))
                val groups = dao.observeFilteredSongs("local", "hires", query).first()
                val count = dao.observeFilteredSongCount("local", "hires", query).first()
                val buckets = dao.observeFilteredLetterBuckets("local", "hires", query).first()
                val page = dao.pagingFilteredSongs("local", "hires", query)
                    .load(PagingSource.LoadParams.Refresh(null, 100, true)) as PagingSource.LoadResult.Page
                assertEquals(playback.map { it.id }, groups.map { it.id })
                assertEquals(playback.map { it.id }, page.data.map { it.id })
                assertEquals(playback.size, count)
                assertEquals(count, buckets.sumOf { it.count })
                val actualPositions = mutableMapOf<Char, Int>()
                var offset = 0
                buckets.forEach { bucket ->
                    actualPositions.putIfAbsent(bucket.letter.single(), offset)
                    offset += bucket.count
                }
                val expectedPositions = mutableMapOf<Char, Int>()
                playback.forEachIndexed { index, track ->
                    // Letters fold diacritics now: "Éclair" is under E and "Đường" under D.
                    val initial = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(track.title).firstOrNull()?.uppercaseChar() ?: '#'
                    expectedPositions.putIfAbsent(if (initial in 'A'..'Z') initial else '#', index)
                }
                assertEquals(expectedPositions, actualPositions)
            }
        } finally { db.close() }
    }

    @Test fun albumReadKeepsAllFiveHundredTracksInDiscOrder() = runBlocking {
        val db = database()
        try {
            db.trackDao().insertScannedTracks((500 downTo 1).map {
                TrackEntity(sourceId = 1, uri = "album:$it", title = "Song $it", albumId = 7,
                    discNumber = (it - 1) / 100 + 1, trackNumber = (it - 1) % 100 + 1)
            })
            val album = db.trackDao().getByAlbumId(7)
            assertEquals(500, album.size)
            assertEquals((1..500).map { "album:$it" }, album.map { it.uri })
        } finally { db.close() }
    }

    @Test fun collectionQueriesReturnSelectedAndUnknownGroupsWithoutExcludedTracks() = runBlocking {
        val db = database()
        try {
            val dao = db.trackDao()
            val albumTitle = "Mùa / 100%20"
            val artist = "Nghệ sĩ / 100%20"
            val genre = "Jazz & Blues / 100%20"
            val albumId = db.libraryDao().insertAlbum(AlbumEntity(title = albumTitle))
            dao.insertScannedTracks(listOf(
                TrackEntity(sourceId = 1, uri = "selected", title = "Selected", albumId = albumId,
                    albumArtist = artist, genre = genre, year = 2026),
                TrackEntity(sourceId = 1, uri = "unknown-null", title = "Unknown null"),
                TrackEntity(sourceId = 1, uri = "unknown-blank", title = "Unknown blank", albumArtist = " \t", genre = " "),
                TrackEntity(sourceId = 1, uri = "unknown-label", title = "Unknown label",
                    albumArtist = "Nghệ sĩ không rõ", genre = "Không rõ thể loại", year = 2026),
                TrackEntity(sourceId = 1, uri = "hidden", title = "Hidden", albumId = albumId,
                    albumArtist = artist, genre = genre, year = 2026, isExcluded = true),
                TrackEntity(sourceId = 1, uri = "hidden-unknown", title = "Hidden unknown", isExcluded = true),
            ))
            assertEquals(listOf("selected"), dao.observeByAlbumTitle(albumTitle).first().map { it.uri })
            assertEquals(listOf("selected"), dao.observeByArtist(artist).first().map { it.uri })
            assertEquals(listOf("selected"), dao.observeByGenre(genre).first().map { it.uri })
            assertEquals(setOf("selected", "unknown-label"), dao.observeByYear(2026).first().map { it.uri }.toSet())
            assertEquals(setOf("unknown-null", "unknown-blank", "unknown-label"),
                dao.observeUnknownArtist("Nghệ sĩ không rõ").first().map { it.uri }.toSet())
            assertEquals(setOf("unknown-null", "unknown-blank", "unknown-label"),
                dao.observeUnknownGenre("Không rõ thể loại").first().map { it.uri }.toSet())
            assertEquals(setOf("unknown-null", "unknown-blank"),
                dao.observeUnknownYear().first().map { it.uri }.toSet())
        } finally { db.close() }
    }

    @Test fun currentTrackFlowEmitsEditsWithoutChangingUri() = runBlocking {
        val db = database()
        try {
            val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "playing", title = "Before"))
            assertEquals("Before", db.trackDao().observeByUri("playing").first()?.title)
            val update = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(5_000) { db.trackDao().observeByUri("playing").first { it?.title == "After" && it.artworkId == 42L } }
            }
            db.trackDao().updateMetadata(id, "After", "Artist", "Jazz", 2026, 1, 1)
            db.trackDao().setArtworkId(id, 42)
            assertEquals("After", update.await()?.title)
        } finally { db.close() }
    }
}
