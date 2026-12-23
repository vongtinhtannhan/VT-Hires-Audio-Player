package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import hires.vppdangngoan.vthiresaudio.core.database.*
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class ScanAndLyricsEfficiencyTest {
    private fun inDatabase(block: suspend (MusicDatabase) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try { block(db) } finally { db.close() }
    }

    @Test fun playlistRowsShowVisibleSongsAndTheFirstCover() = inDatabase { db ->
        val ids = (1..3).map { db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "$it", title = "$it", artworkId = 10L + it)) }
        val list = db.playlistDao().createWithTracks("A", listOf(ids[2], ids[0], ids[1]))
        val empty = db.playlistDao().createWithTracks("B", emptyList())
        assertEquals(listOf(PlaylistSummary(list, 3, 13), PlaylistSummary(empty, 0, null)), db.playlistDao().observeSummaries().first().sortedBy { it.playlistId })
        db.libraryExclusionDao().excludeTrack(db.trackDao().findByUri("3")!!)
        assertEquals("a hidden song is neither counted nor shown", PlaylistSummary(list, 2, 11), db.playlistDao().observeSummaries().first().first { it.playlistId == list })
    }

    @Test fun rescanOfUnchangedFilesDoesNotQueryPerFile() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val count = 150
        val xml = buildString {
            append("<?xml version=\"1.0\"?><d:multistatus xmlns:d=\"DAV:\"><d:response><d:href>/music/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>")
            repeat(count) { append("<d:response><d:href>/music/s$it.flac</d:href><d:propstat><d:prop><d:getcontentlength>5000</d:getcontentlength><d:getlastmodified>Tue, 10 Nov 2026 10:00:00 GMT</d:getlastmodified><d:resourcetype/></d:prop></d:propstat></d:response>") }
            append("</d:multistatus>")
        }.toByteArray()
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) { while (!server.isClosed) runCatching { server.accept().use { socket ->
            val input = socket.getInputStream(); val head = StringBuilder()
            while (!head.endsWith("\r\n\r\n")) { val b = input.read(); if (b < 0) break; head.append(b.toChar()) }
            repeat(Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0) { input.read() }
            val listing = head.startsWith("PROPFIND"); val body = if (listing) xml else ByteArray(0)
            socket.getOutputStream().apply { write("HTTP/1.1 ${if (listing) "207 Multi-Status" else "404 Not Found"}\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
        } } }
        val selects = AtomicInteger()
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java)
            .setQueryCallback(RoomDatabase.QueryCallback { sql, _ -> if (sql.trimStart().startsWith("SELECT", true)) selects.incrementAndGet() }, { it.run() }).build()
        try {
            val id = db.musicSourceDao().upsert(MusicSourceEntity(name = "NAS", type = "webdav", rootUri = "webdav://t"))
            // An old cover stored in the database only, and one whose file is gone: that song must be read again.
            val stored = db.artworkDao().upsert(ArtworkEntity(uri = "a", mimeType = null, data = byteArrayOf(1)))
            val lost = db.artworkDao().upsert(ArtworkEntity(uri = "b", mimeType = null, filePath = "/gone.jpg"))
            val time = java.time.Instant.parse("2026-11-10T10:00:00Z").toEpochMilli()
            db.trackDao().upsertAll((0 until count).map { TrackEntity(sourceId = id, uri = "webdav://$id/s$it.flac", title = "S$it", fileSize = 5000, modifiedAt = time,
                artworkId = when (it) { 1 -> stored; 2 -> lost; else -> null },
                sidecarFingerprint = "|", metadataVersion = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION, playCount = it) })
            selects.set(0)
            var last: RemoteScanProgress? = null
            RemoteMusicScanner(context, db).scan(RemoteSourceConfig(id, "webdav", "NAS", "http://127.0.0.1:${server.localPort}/music"), slowMode = false) { last = it }
            assertEquals(count - 1, last!!.skipped)
            assertEquals(1, last!!.imported)
            assertTrue("${selects.get()} SELECT for $count unchanged songs", selects.get() < 40)
            assertEquals(count, db.trackDao().observeAll().first().size)
            assertEquals("a re-read song keeps its plays", 2, db.trackDao().findByUri("webdav://$id/s2.flac")!!.playCount)
        } finally { server.close(); db.close() }
    }

    @Test fun rateAndRemainingTimeStayUsefulOnSlowSources() {
        assertEquals("0.4 bài/giây · còn 25p", scanRateText(completed = 40, total = 640, elapsedMs = 100_000))
        assertEquals("12 bài/giây · còn 5s", scanRateText(completed = 120, total = 180, elapsedMs = 10_000))
        assertEquals("", scanRateText(completed = 1, total = 500, elapsedMs = 100))
        assertEquals("2.0 bài/giây", scanRateText(completed = 20, total = 20, elapsedMs = 10_000))
    }

    @Test fun foundLyricsAreSavedWithTheirSongOnly() = inDatabase { db ->
        val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "a", title = "a"))
        assertTrue(db.saveFoundLyrics(id, "a", "la"))
        assertEquals("la", db.lyricsDao().findById(db.trackDao().findByUri("a")!!.lyricsId!!)!!.content)
        assertTrue(db.saveTranslation(id, "en", "x"))
        // The song was removed while its lyrics were on their way.
        assertFalse(db.saveFoundLyrics(id + 99, "gone", "la"))
        assertFalse(db.saveTranslation(id + 99, "en", "x"))
        assertNull(db.lyricsTranslationDao().findByTrackIdAndLanguage(id + 99, "en"))
    }

    @Test fun lyricsAreNotSavedDuringMaintenanceAndTheCallerGoesOn() = inDatabase { db ->
        val id = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "a", title = "a"))
        val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
        kotlinx.coroutines.coroutineScope {
            launch { LibraryMutationGate.maintain { entered.complete(Unit); release.await() } }
            entered.await()
            assertFalse(db.saveFoundLyrics(id, "a", "la"))
            release.complete(Unit)
        }
        assertTrue(db.saveFoundLyrics(id, "a", "la"))
    }
}
