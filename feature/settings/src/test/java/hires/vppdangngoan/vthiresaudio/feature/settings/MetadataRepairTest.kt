package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.core.model.MetadataText
import hires.vppdangngoan.vthiresaudio.core.common.BoundedLyricsReader
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.IOException
import java.text.Normalizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class MetadataRepairTest {
    @Test fun searchAndVoiceAgreeForDecomposedVietnameseAndLiteralWildcards() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val text = "Đặng Thái Sơn 100%_[live]"
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = Normalizer.normalize(text, Normalizer.Form.NFD)))
            for (query in listOf("ĐẶNG", Normalizer.normalize("Thái", Normalizer.Form.NFD), "%_", "[live]")) {
                val songs = db.trackDao().getFilteredPlaybackTracks("all", "all", query)
                val voice = db.libraryDao().searchLibraryPage(query, 20, 0)
                assertEquals(query, 1, songs.size)
                assertEquals(songs.map { it.id }, voice.map { it.id })
            }
            assertEquals(text, db.trackDao().findByUri("song")!!.title)
        } finally { db.close() }
    }

    @Test fun editedArtistAndAlbumSurviveRescanWithoutChangingTrackIdentity() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val oldArtist = db.libraryDao().upsertArtist(ArtistEntity(name = "Cũ"))
            val album = db.libraryDao().upsertAlbum(AlbumEntity(title = "Tuyển tập", artistId = oldArtist))
            val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Cũ", artistId = oldArtist, albumId = album))
            db.trackDao().editMetadata(id, "Tên mới", "Ca sĩ mới", "Various Artists", "Việt Nam", 2026, 2, 1)
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Server changed", albumArtist = "Server artist"))
            val track = db.trackDao().findBySourceUri(1, "song")!!
            assertEquals(id, track.id)
            assertEquals("Tên mới", track.title)
            assertEquals("Ca sĩ mới", db.trackDao().findArtistById(track.artistId!!)!!.name)
            val ownerId = db.trackDao().findAlbumById(track.albumId!!)!!.artistId!!
            db.musicSourceDao().cleanupOrphans()
            assertEquals("Various Artists", db.trackDao().findArtistById(ownerId)!!.name)
            assertEquals(1, db.trackDao().observeByArtist("Ca sĩ mới").first().size)
            assertTrue(track.metadataEdited)
            assertTrue(track.originalMetadata!!.contains("Server changed"))
        } finally { db.close() }
    }

    @Test fun explicitUserTextIsNormalizedWithoutGuessingItsEncoding() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "literal", title = "Old"))
            db.trackDao().updateMetadata(id, "Â§", null, null, null, null, null)
            assertEquals("Â§", db.trackDao().findByUri("literal")!!.title)
        } finally { db.close() }
    }

    @Test fun sameUriInDifferentSourcesStaysIndependentAndUsesIndex() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "same", title = "One"))
            db.trackDao().upsert(TrackEntity(sourceId = 2, uri = "same", title = "Two"))
            assertEquals("One", db.trackDao().findBySourceUri(1, "same")!!.title)
            assertEquals("Two", db.trackDao().findBySourceUri(2, "same")!!.title)
            db.openHelper.writableDatabase.query("EXPLAIN QUERY PLAN SELECT * FROM tracks WHERE uri = 'same' LIMIT 1").use { c ->
                assertTrue(c.moveToFirst())
                assertTrue(c.getString(3).contains("index_tracks_uri"))
            }
        } finally { db.close() }
    }

    @Test fun mojibakeRepairKeepsValidVietnameseAndOriginalBytesRecoverable() {
        val correct = "Âm thanh — Đặng Thái Sơn"
        assertEquals(correct, MetadataText.clean(correct))
        val broken = "Đặng Thái Sơn".toByteArray(Charsets.UTF_8).toString(Charsets.ISO_8859_1)
        assertEquals("Đặng Thái Sơn", MetadataText.clean(broken))
        assertEquals("François", MetadataText.clean("François"))
    }

    @Test fun lrcReadsUnicodeBomsAndRejectsMalformedInput() = runBlocking {
        val text = "[00:01.00]Đặng Thái Sơn"
        for ((bom, charset) in listOf(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) to Charsets.UTF_8,
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE,
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE)) {
            assertEquals(text, BoundedLyricsReader.read(ByteArrayInputStream(bom + text.toByteArray(charset))))
        }
        try { BoundedLyricsReader.read(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28))); fail("Invalid UTF-8 accepted") }
        catch (_: java.nio.charset.CharacterCodingException) { }
    }

    @Test fun oversizedLrcStopsReadingAtTheByteLimit() = runBlocking {
        var readBytes = 0
        val input = object : InputStream() {
            override fun read(): Int { readBytes++; return 65 }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                readBytes += length
                buffer.fill(65, offset, offset + length)
                return length
            }
        }
        try { BoundedLyricsReader.read(input); fail("Unbounded input accepted") } catch (_: IOException) { }
        assertEquals(BoundedLyricsReader.MAX_BYTES + 1, readBytes)
    }

    @Test fun lyricPagesDoNotSkipSongsWhenProcessedRowsLeaveTheMissingSet() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            db.trackDao().upsertAll((1..130).map { TrackEntity(sourceId = 1, uri = "song:$it", title = "Song $it") })
            val seen = mutableSetOf<Long>()
            var afterId = 0L
            while (true) {
                val page = db.trackDao().lyricsWorkPage(afterId, false, 64)
                if (page.isEmpty()) break
                assertTrue(page.size <= 64)
                afterId = page.last().id
                for (track in page) {
                    assertTrue(seen.add(track.id))
                    val lyric = db.lyricsDao().upsert(LyricsEntity(uri = track.uri, content = "Lyrics", updatedAt = 0))
                    db.trackDao().setLyricsId(track.id, lyric)
                }
            }
            assertEquals(130, seen.size)
            assertEquals(0, db.trackDao().lyricsWorkCount(false))
        } finally { db.close() }
    }

    @Test fun failedForcedTranslationKeepsPreviousLanguages() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            db.lyricsTranslationDao().upsert(LyricsTranslationEntity(7, "vi", "Giữ lại", 0))
            db.lyricsTranslationDao().upsert(LyricsTranslationEntity(7, "en", "Keep", 0))
            try { db.lyricsTranslationDao().replaceAfterSuccess(7, "vi") { throw IOException("Model download failed") } }
            catch (_: IOException) { }
            assertEquals("Giữ lại", db.lyricsTranslationDao().findByTrackIdAndLanguage(7, "vi")!!.content)
            db.lyricsTranslationDao().replaceAfterSuccess(7, "vi") { "Mới" }
            assertEquals("Keep", db.lyricsTranslationDao().findByTrackIdAndLanguage(7, "en")!!.content)
            assertEquals("Mới", db.lyricsTranslationDao().findByTrackIdAndLanguage(7, "vi")!!.content)
        } finally { db.close() }
    }

    @Test fun observingLyricsAndTranslationsClearsDeletedValuesAndSeparatesLanguages() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val lyric = db.lyricsDao().upsert(LyricsEntity(uri = "a", content = "A", updatedAt = 0))
            val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "a", title = "A", lyricsId = lyric))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "b", title = "B"))
            db.lyricsTranslationDao().upsert(LyricsTranslationEntity(id, "en", "English", 0))
            db.lyricsTranslationDao().upsert(LyricsTranslationEntity(id, "vi", "Tiếng Việt", 0))
            assertNull(db.lyricsDao().observeContent("b").first())
            assertEquals("English", db.lyricsTranslationDao().observeForUri("a", "en").first()!!.content)
            db.lyricsDao().deleteById(lyric)
            assertNull(db.lyricsDao().observeContent("a").first())
            assertEquals("Tiếng Việt", db.lyricsTranslationDao().observeForUri("a", "vi").first()!!.content)
        } finally { db.close() }
    }
}
