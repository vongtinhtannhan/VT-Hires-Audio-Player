package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkEntity
import hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class RemoteScanUserDataTest {
    /** One folder with one changed song; every read of the song itself answers 404. */
    private fun webDavServer(): ServerSocket {
        val xml = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">
            <d:response><d:href>/music/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
            <d:response><d:href>/music/song.flac</d:href><d:propstat><d:prop><d:getcontentlength>5000</d:getcontentlength>
            <d:getlastmodified>Tue, 10 Nov 2026 10:00:00 GMT</d:getlastmodified><d:resourcetype/></d:prop></d:propstat></d:response>
            </d:multistatus>""".toByteArray()
        val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket ->
                    val input = socket.getInputStream()
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) { val b = input.read(); if (b < 0) break; head.append(b.toChar()) }
                    val length = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                    repeat(length) { input.read() }
                    val listing = head.startsWith("PROPFIND")
                    val body = if (listing) xml else ByteArray(0)
                    val out = socket.getOutputStream()
                    out.write("HTTP/1.1 ${if (listing) "207 Multi-Status" else "404 Not Found"}\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(body); out.flush()
                }
            }
        }
        return server
    }

    @Test fun changesMadeWhileTheScanRunsAreKept() = runBlocking {
        val context: Context = RuntimeEnvironment.getApplication()
        val db = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        val server = webDavServer()
        try {
            val sourceId = db.musicSourceDao().upsert(MusicSourceEntity(name = "NAS", type = "webdav", rootUri = "webdav://test"))
            val uri = "webdav://$sourceId/song.flac"
            val dao = db.trackDao()
            val oldCover = db.artworkDao().upsert(ArtworkEntity(uri = "old", mimeType = null))
            dao.upsert(TrackEntity(sourceId = sourceId, uri = uri, title = "Song", fileSize = 1, artworkId = oldCover))
            val newCover = db.artworkDao().upsert(ArtworkEntity(uri = "new", mimeType = null))
            val lyrics = db.lyricsDao().upsert(LyricsEntity(uri = uri, content = "[00:01.00]Hi", updatedAt = 1))
            var changed = false
            RemoteMusicScanner(context, db).scan(
                RemoteSourceConfig(sourceId, "webdav", "NAS", "http://127.0.0.1:${server.localPort}/music"), slowMode = false) {
                // The song was read, but its row is still waiting in the batch.
                if (!changed) {
                    changed = true
                    dao.upsert(dao.findByUri(uri)!!.copy(isFavorite = true, favoriteAt = 42L, playCount = 7, lastPlayedAt = 99L,
                        artworkId = newCover, lyricsId = lyrics))
                }
            }
            assertTrue(changed)
            val track = dao.findByUri(uri)!!
            assertEquals("the scan must have updated the file facts", 5000L, track.fileSize)
            assertTrue(track.isFavorite)
            assertEquals(42L, track.favoriteAt)
            assertEquals(7, track.playCount)
            assertEquals(99L, track.lastPlayedAt)
            assertEquals(newCover, track.artworkId)
            assertEquals(lyrics, track.lyricsId)
        } finally { server.close(); db.close() }
    }
}
