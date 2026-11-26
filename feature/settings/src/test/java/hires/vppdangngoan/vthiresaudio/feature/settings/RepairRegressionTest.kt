package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.source.navidrome.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class RepairRegressionTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private fun database() = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()

    @Test fun resyncDoesNotUndoLocalUnfavorite() = runBlocking {
        val db = database()
        try {
            val api = java.lang.reflect.Proxy.newProxyInstance(NavidromeApi::class.java.classLoader, arrayOf(NavidromeApi::class.java)) { _, method, _ ->
                when (method.name) {
                    "ping" -> SubsonicResponse(SubsonicStatus("ok"))
                    "albums" -> SubsonicResponse(AlbumListStatus("ok", albumList2 = AlbumListPayload(listOf(Child(id = "album", name = "Album", artist = "Artist")))))
                    "album" -> SubsonicResponse(AlbumDetailStatus("ok", album = AlbumDetailPayload(listOf(Child(id = "42", title = "Song", starred = "2026-10-28")))))
                    "lyricsBySongId" -> SubsonicResponse(LyricsStatus("ok"))
                    else -> error("Unexpected API call: ${method.name}")
                }
            } as NavidromeApi
            val repository = NavidromeSyncRepository(db, context) { api }
            repository.sync("https://nas", "Alice", "secret")
            val uri = NavidromeIdentity.uri("https://nas", "Alice", "42")
            val id = db.trackDao().findByUri(uri)!!.id
            assertTrue(db.trackDao().findByUri(uri)!!.isFavorite)
            db.trackDao().setFavorite(id, false)
            repository.sync("https://nas", "Alice", "secret")
            assertFalse(db.trackDao().findByUri(uri)!!.isFavorite)
            assertNull(db.trackDao().findByUri(uri)!!.favoriteAt)
        } finally { db.close() }
    }

    @Test fun restoringAnExplicitEmptyExclusionSnapshotClearsCurrentRules() = runBlocking {
        val db = database()
        try {
            val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "keep", title = "Keep"))
            db.libraryExclusionDao().excludeTrack(db.trackDao().findByUri("keep")!!)
            val document = BackupDocument(JSONObject(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), exclusionsPresent = true)
            UserDataBackup.restoreDatabase(db, document)
            assertTrue(db.libraryExclusionDao().getAll().isEmpty())
            assertFalse(db.trackDao().findByUri("keep")!!.isExcluded)
            assertEquals(id, db.trackDao().findByUri("keep")!!.id)
        } finally { db.close() }
    }

    @Test fun navidromeMigrationPreservesRelationshipsAndSeparatesAccounts() = runBlocking {
        val db = database()
        try {
            context.getSharedPreferences("navidrome_legacy_owners", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("navidrome_settings", Context.MODE_PRIVATE).edit().clear().commit()
            NavidromeCredentialVault.save(context, "https://nas", "Alice", "secret").getOrThrow()
            NavidromeCredentialVault.load(context)
            val source = db.musicSourceDao().upsert(MusicSourceEntity(name = "Old", type = "NAVIDROME", rootUri = "https://nas"))
            val lyric = db.lyricsDao().upsert(LyricsEntity(uri = "navidrome://42", content = "hello", updatedAt = 0))
            val id = db.trackDao().upsert(TrackEntity(sourceId = source, uri = "navidrome://42", title = "Alice song", isFavorite = true, lyricsId = lyric))
            val playlist = db.playlistDao().insert(PlaylistEntity(name = "Keep"))
            db.playlistDao().appendTrack(playlist, id)
            db.libraryExclusionDao().excludeTrack(db.trackDao().findByUri("navidrome://42")!!)
            assertEquals(source, bindNavidromeSource(context, db, "https://nas", "Alice"))
            val canonical = NavidromeIdentity.uri("https://nas", "Alice", "42")
            val migrated = db.trackDao().findByUri(canonical)!!
            assertEquals(id, migrated.id)
            assertTrue(migrated.isFavorite)
            assertTrue(migrated.isExcluded)
            assertEquals(listOf(id), db.playlistDao().trackIds(playlist))
            assertEquals(canonical, db.libraryExclusionDao().getAll().single().key)
            assertEquals(canonical, db.lyricsDao().findById(lyric)!!.uri)
            val other = bindNavidromeSource(context, db, "https://nas", "Bob")
            assertNotEquals(source, other)
            db.trackDao().upsert(TrackEntity(sourceId = other, uri = NavidromeIdentity.uri("https://nas", "Bob", "42"), title = "Bob song"))
            assertEquals("Alice song", db.trackDao().findByUri(canonical)!!.title)
            assertEquals(source, bindNavidromeSource(context, db, "https://nas", "Alice"))
        } finally { db.close() }
    }

    @Test fun sqlGroupsMergeSameNameAlbumsAndHonorFilters() = runBlocking {
        val db = database()
        try {
            val source = db.musicSourceDao().upsert(MusicSourceEntity(name = "Local", type = "LOCAL", rootUri = "root"))
            val one = db.libraryDao().upsertAlbum(AlbumEntity(title = "Greatest Hits", artistId = 1))
            val two = db.libraryDao().upsertAlbum(AlbumEntity(title = "Greatest Hits", artistId = 2))
            db.trackDao().upsertAll(listOf(
                TrackEntity(sourceId = source, uri = "one", title = "Alpha", albumId = one, albumArtist = "A", folder = "Live", qualityCategory = "Hires"),
                TrackEntity(sourceId = source, uri = "two", title = "Beta", albumId = two, albumArtist = "B", folder = "live", qualityCategory = "Lossy")))
            // Same title, different album artists: one album.
            assertEquals(one, two)
            val groups = db.trackDao().observeLibraryGroups("album", "all", "all", "").first()
            assertEquals(listOf(one), groups.map { it.albumId })
            assertEquals(2, groups.single().count)
            assertEquals(2, db.trackDao().observeLibraryGroups("folder", "all", "all", "").first().size)
            assertEquals(listOf(one), db.trackDao().observeLibraryGroups("album", "LOCAL", "Hires", "Alp").first().map { it.albumId })
            assertEquals(listOf("one"), db.trackDao().queueSnapshot("LOCAL", "Hires", "Alp").map { it.uri })
            assertNull(db.trackDao().queueStart("all", "Hires", "", "two", false))
        } finally { db.close() }
    }

    @Test fun artworkDiskAccountingAndDeletionUseActualFiles() {
        val dir = File(context.filesDir, "artwork").apply { mkdirs() }
        File(dir, "test.image").writeBytes(ByteArray(120))
        File(dir, "test.thumb.jpg").writeBytes(ByteArray(30))
        assertTrue(ArtworkFileStore.diskBytes(context) >= 150)
        ArtworkFileStore.clearFiles(context)
        assertEquals(0L, ArtworkFileStore.diskBytes(context))
    }

    @Test fun maintenanceDrainsCancelledWritersAndReopensAfterFailure() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val writes = mutableListOf<String>()
        val writer = launch { LibraryMutationGate.write { started.complete(Unit); try { awaitCancellation() } finally { writes += "stopped" } } }
        started.await()
        LibraryMutationGate.maintain { assertEquals(listOf("stopped"), writes) }
        writer.join()
        try { LibraryMutationGate.maintain { error("injected") } } catch (_: IllegalStateException) { }
        assertEquals(42, LibraryMutationGate.write { 42 })
    }

    @Test fun backupWithMissingTracksDoesNotDeleteExistingFavorites() = runBlocking {
        val db = database()
        try {
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "keep", title = "Keep", isFavorite = true))
            val doc = BackupDocument(JSONObject(), listOf("missing"), emptyList(), emptyList(), emptyList(), emptyList())
            try { UserDataBackup.restoreDatabase(db, doc); fail("Missing tracks accepted") } catch (_: IllegalArgumentException) { }
            assertTrue(db.trackDao().findByUri("keep")!!.isFavorite)
        } finally { db.close() }
    }
}
