package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import androidx.room.Room
import androidx.room.util.TableInfo
import androidx.room.util.ViewInfo
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class LibraryExclusionTest {
    private suspend fun inDatabase(block: suspend (MusicDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try { block(db) } finally { db.close() }
    }

    @Test fun excludingSongPreservesMetadataAndPlaylistMembership() = runBlocking { inDatabase { db ->
        val track = TrackEntity(sourceId = 1, uri = "file:///Music/song.wav", title = "Song", isFavorite = true, playCount = 7)
        val id = db.trackDao().upsert(track)
        val playlist = db.playlistDao().insert(PlaylistEntity(name = "Keep me"))
        db.playlistDao().appendTrack(playlist, id)
        db.playbackHistoryDao().insert(PlaybackHistoryEntity(trackId = id, playedAt = 123))
        db.libraryExclusionDao().excludeTrack(track.copy(id = id))
        assertTrue(db.libraryDao().observeSongs().first().isEmpty())
        assertTrue(db.trackDao().observeFavorites().first().isEmpty())
        assertTrue(db.playlistDao().getTracksPage(playlist, 50, 0).isEmpty())
        assertEquals(listOf(track.uri), db.playlistDao().getTrackUris(playlist))
        assertEquals(1, db.playbackHistoryDao().observePlayCount().first())
        val stored = requireNotNull(db.trackDao().findByUri(track.uri))
        assertTrue(stored.isExcluded)
        assertTrue(stored.isFavorite)
        assertEquals(7, stored.playCount)
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single())
        assertEquals(id, db.libraryDao().observeSongs().first().single().id)
        assertEquals(id, db.playlistDao().getTracksPage(playlist, 50, 0).single().id)
    } }

    @Test fun folderRulesAreSourceScopedAndApplyToFutureImports() = runBlocking { inDatabase { db ->
        val first = TrackEntity(sourceId = 1, uri = "test://a", title = "A", folder = "100%_mix")
        val id = db.trackDao().upsert(first)
        db.trackDao().upsert(first.copy(sourceId = 2, uri = "test://other-source"))
        db.trackDao().upsert(first.copy(uri = "test://other-folder", folder = "100xxAmix"))
        db.libraryExclusionDao().excludeFolders(listOf(first.copy(id = id)))
        db.trackDao().upsertAll(listOf(first.copy(uri = "test://new", isFavorite = true), first.copy(uri = "test://new-visible", folder = "Elsewhere")))
        assertEquals(setOf("test://other-source", "test://other-folder", "test://new-visible"), db.libraryDao().observeSongs().first().map { it.uri }.toSet())
        assertTrue(requireNotNull(db.trackDao().findByUri("test://new")).isExcluded)
        assertTrue(requireNotNull(db.trackDao().findByUri("test://new")).isFavorite)
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single())
        assertEquals(5, db.libraryDao().observeSongs().first().size)
    } }

    @Test fun rescanOfExcludedSongKeepsItsIdFavoritesAndPlaylistLinks() = runBlocking { inDatabase { db ->
        val track = TrackEntity(sourceId = 1, uri = "test://song", title = "Before", isFavorite = true, playCount = 9)
        val id = db.trackDao().upsert(track)
        val playlist = db.playlistDao().insert(PlaylistEntity(name = "Playlist"))
        db.playlistDao().appendTrack(playlist, id)
        db.libraryExclusionDao().excludeTrack(track.copy(id = id))
        db.trackDao().upsert(track.copy(title = "Scanned again", isFavorite = false, playCount = 0))
        val stored = requireNotNull(db.trackDao().findByUri(track.uri))
        assertEquals(id, stored.id)
        assertTrue(stored.isFavorite)
        assertEquals(9, stored.playCount)
        assertTrue(stored.isExcluded)
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single())
        assertEquals(id, db.playlistDao().getTracksPage(playlist, 50, 0).single().id)
    } }

    @Test fun restoringFolderDoesNotOverrideIndividualSongRule() = runBlocking { inDatabase { db ->
        val track = TrackEntity(sourceId = 1, uri = "file:///Music/Album/song.wav", title = "Song")
        // Simulate a pre-migration row whose folder was derived only in the UI.
        val id = db.trackDao().insertScannedTrack(track)
        val secondId = db.trackDao().insertScannedTrack(track.copy(uri = "file:///Music/Album/second.wav", title = "Second"))
        val stored = requireNotNull(db.trackDao().findByUri(track.uri))
        db.libraryExclusionDao().excludeTrack(stored)
        val second = requireNotNull(db.trackDao().findByUri("file:///Music/Album/second.wav"))
        db.libraryExclusionDao().excludeFolders(listOf(second))
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single { it.kind == "track" })
        assertTrue(db.libraryDao().observeSongs().first().isEmpty())
        db.libraryExclusionDao().excludeTrack(stored)
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single { it.kind == "folder" })
        assertEquals(listOf(secondId), db.libraryDao().observeSongs().first().map { it.id })
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single())
        assertEquals(setOf(id, secondId), db.libraryDao().observeSongs().first().map { it.id }.toSet())
    } }

    @Test fun hiddenAlbumArtistAndSearchResultsStayOutOfLibrary() = runBlocking { inDatabase { db ->
        val artist = db.libraryDao().upsertArtist(ArtistEntity(name = "Artist"))
        val album = db.libraryDao().upsertAlbum(AlbumEntity(title = "Album", artistId = artist))
        val track = TrackEntity(sourceId = 1, uri = "test://hidden", title = "Find me", albumId = album, artistId = artist)
        val id = db.trackDao().upsert(track)
        db.libraryExclusionDao().excludeTrack(track.copy(id = id))
        assertTrue(db.libraryDao().searchLibraryPage("Find", 50, 0).isEmpty())
        assertTrue(db.trackDao().getPlaybackPage("all", 50, 0).isEmpty())
        assertEquals(0, db.libraryDao().observeAlbumCount().first())
        assertEquals(0, db.libraryDao().observeArtistCount().first())
        assertTrue(db.libraryDao().observeAlbums().first().isEmpty())
        assertTrue(db.libraryDao().observeArtists().first().isEmpty())
        assertNotNull(db.trackDao().findAlbumById(album))
        assertNotNull(db.trackDao().findArtistById(artist))
    } }

    @Test fun playlistReorderingPreservesHiddenMembers() = runBlocking { inDatabase { db ->
        val tracks = listOf("A", "B", "C").map { TrackEntity(sourceId = 1, uri = "test://$it", title = it) }
        val ids = tracks.map { db.trackDao().upsert(it) }
        val playlist = db.playlistDao().insert(PlaylistEntity(name = "Playlist"))
        ids.forEach { db.playlistDao().appendTrack(playlist, it) }
        db.libraryExclusionDao().excludeTrack(tracks[0].copy(id = ids[0]))
        db.playlistDao().moveTrack(playlist, 1, 0)
        assertEquals(listOf("C", "B"), db.playlistDao().getTracksPage(playlist, 50, 0).map { it.title })
        db.libraryExclusionDao().allowAgain(db.libraryExclusionDao().getAll().single())
        assertEquals(listOf("A", "C", "B"), db.playlistDao().getTracksPage(playlist, 50, 0).map { it.title })
    } }

    @Test fun migrationFrom11PreservesExistingLibraryAndAddsReversibleExclusion() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val schema = javaClass.classLoader!!.getResourceAsStream("library-schema-11.json")!!.bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        // Use memory databases: Robolectric's native file VFS cannot open the
        // Android application database path on this Windows host.
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null).callback(object : SupportSQLiteOpenHelper.Callback(11) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (index in 0 until entities.length()) {
                        val entity = entities.getJSONObject(index)
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                        val indexes = entity.optJSONArray("indices")
                        if (indexes != null) for (entry in 0 until indexes.length()) db.execSQL(indexes.getJSONObject(entry).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (index in 0 until setup.length()) db.execSQL(setup.getString(index))
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = error("Migration is invoked explicitly")
            }).build())
        val expected = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val migrated = helper.writableDatabase
            migrated.execSQL("INSERT INTO tracks(sourceId, uri, title, dateAdded, playCount, isFavorite, modifiedAt, scanGeneration, qualityCategory) VALUES(1, 'test://existing', 'Original', 123, 7, 1, 0, 0, 'Lossless')")
            MIGRATION_11_12.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_12_13.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_13_14.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_14_15.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_15_16.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_16_17.migrate(migrated)
            hires.vppdangngoan.vthiresaudio.core.database.MIGRATION_17_18.migrate(migrated)
            val fresh = expected.openHelper.writableDatabase
            assertEquals(TableInfo.read(fresh, "tracks"), TableInfo.read(migrated, "tracks"))
            assertEquals(TableInfo.read(fresh, "library_exclusions"), TableInfo.read(migrated, "library_exclusions"))
            assertEquals(ViewInfo.read(fresh, "library_tracks"), ViewInfo.read(migrated, "library_tracks"))
            migrated.query("SELECT title, playCount, isFavorite, isExcluded FROM tracks").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Original", cursor.getString(0))
                assertEquals(7, cursor.getInt(1))
                assertEquals(1, cursor.getInt(2))
                assertEquals(0, cursor.getInt(3))
            }
            migrated.execSQL("UPDATE tracks SET isExcluded = 1")
            migrated.query("SELECT COUNT(*) FROM library_tracks").use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
            migrated.execSQL("UPDATE tracks SET isExcluded = 0")
            migrated.query("SELECT COUNT(*) FROM library_tracks").use { it.moveToFirst(); assertEquals(1, it.getInt(0)) }
        } finally { expected.close(); helper.close() }
    }
}
