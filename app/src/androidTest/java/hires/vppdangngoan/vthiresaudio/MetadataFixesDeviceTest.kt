package hires.vppdangngoan.vthiresaudio

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.media3.common.MediaItem
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.feature.player.LyricsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteMusicScanner
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourceConfig
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.source.local.LocalMusicScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.*
import org.junit.Assert.*
import java.io.File
import java.net.ServerSocket
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicLong

/** Uses a separate application ID; refuses to alter the normal installed app. */
class MetadataFixesDeviceTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val db get() = MusicDatabaseProvider.get(context)
    private var sourceId: Long? = null
    private var directory: File? = null
    private var controller: PlaybackController? = null

    @Before fun requireIsolatedInstall() {
        Assume.assumeTrue("Run with -PdeviceTestBuildType=validation", context.packageName.endsWith(".validation"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).forEach { activity ->
                    activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
        }
        directory = File.createTempFile("metadata-device-", "", context.cacheDir).also { it.delete(); it.mkdirs() }
        sourceId = runBlocking { db.musicSourceDao().upsert(MusicSourceEntity(name = "Metadata regression", type = "LOCAL", rootUri = Uri.fromFile(directory).toString())) }
    }

    @After fun cleanup() = runBlocking {
        withContext(Dispatchers.Main) { controller?.let { it.pause(); it.clearQueue(); it.release() } }
        sourceId?.let { id -> LibraryMutationGate.maintain { db.musicSourceDao().removeSourceAndLibrary(id) } }
        directory?.let { dir ->
            require(dir.canonicalPath.startsWith(context.cacheDir.canonicalPath + File.separator))
            dir.deleteRecursively()
        }
        Unit
    }

    private fun fixture(name: String): File = File(requireNotNull(directory), name).also { file ->
        InstrumentationRegistry.getInstrumentation().context.assets.open("fresh-tags/$name").use { input -> file.outputStream().use { output -> input.copyTo(output) } }
    }

    @Test fun localScannerReadsFreshVietnameseTagsAndUtf16Lyrics() = runBlocking {
        val files = listOf("id3-v23.mp3", "id3-v24.mp3", "unicode-nfd.flac", "unicode.m4a", "unicode.opus")
        files.forEach(::fixture); fixture("id3-v23.lrc")
        val result = withContext(Dispatchers.IO) { LocalMusicScanner(context).scan(
            Uri.fromFile(directory), requireNotNull(sourceId), slowMode = false,
            onTrack = { db.trackDao().upsert(it) },
            onArtist = { db.libraryDao().upsertArtist(ArtistEntity(name = it)) },
            onAlbum = { title, artist, year -> db.libraryDao().upsertAlbum(AlbumEntity(title = title, artistId = artist, year = year)) },
            onLyrics = { uri, text -> db.lyricsDao().upsert(LyricsEntity(uri = uri, content = text, updatedAt = 0)) },
        ) }
        assertEquals(0, result.failed)
        assertEquals(5, result.imported)
        val albums = mutableSetOf<Long?>()
        for (file in files) {
            val track = db.trackDao().findBySourceUri(requireNotNull(sourceId), Uri.fromFile(File(directory, file)).toString())!!
            assertEquals(file, "Đặng Thái Sơn", track.title)
            assertEquals(file, if (file == "id3-v24.mp3") "Mỹ Tâm" else "Hòa Minzy", track.artistName)
            assertEquals(file, "Tuyển tập Việt", track.albumArtist)
            albums += track.albumId
        }
        assertEquals(1, albums.size)
        val track = db.trackDao().findBySourceUri(requireNotNull(sourceId), Uri.fromFile(File(directory, files.first())).toString())!!
        assertEquals("[00:00.00]Lời tiếng Việt có dấu", db.lyricsDao().findById(track.lyricsId!!)!!.content)
    }

    @Test fun changingToSongWithoutLyricsCannotSavePreviousSongsText() = runBlocking {
        val a = fixture("id3-v23.mp3")
        val b = fixture("id3-v24.mp3")
        val aUri = Uri.fromFile(a).toString(); val bUri = Uri.fromFile(b).toString()
        val lyric = db.lyricsDao().upsert(LyricsEntity(uri = aUri, content = "Lời riêng của A", updatedAt = 0))
        db.trackDao().upsert(TrackEntity(sourceId = requireNotNull(sourceId), uri = aUri, title = "A", lyricsId = lyric))
        db.trackDao().upsert(TrackEntity(sourceId = requireNotNull(sourceId), uri = bUri, title = "B"))
        val player = withContext(Dispatchers.Main) { PlaybackController(context) }.also { controller = it }
        compose.setContent { MaterialTheme { LyricsScreen(playbackController = player) } }
        fun item(uri: String) = MediaItem.Builder().setMediaId(uri).setUri(uri).build()
        withContext(Dispatchers.Main) { player.setQueue(listOf(item(aUri))) }
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Lời riêng của A").fetchSemanticsNodes().isNotEmpty() }
        withContext(Dispatchers.Main) { player.setQueue(listOf(item(bUri))) }
        compose.waitUntil(10_000) { player.snapshot.value.currentUri == bUri }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Lời riêng của A").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Paste LRC lyrics").performTextInput("Lời riêng của B")
        compose.onNodeWithText("Save original").performScrollTo().performClick()
        compose.waitUntil(10_000) { runBlocking { db.trackDao().findByUri(bUri)?.lyricsId?.let { db.lyricsDao().findById(it)?.content } == "Lời riêng của B" } }
        assertEquals("Lời riêng của A", db.lyricsDao().findById(lyric)!!.content)
    }

    @Test fun delayedTransportRetryCannotResumeAfterPause() = runBlocking {
        RangeFixtureServer(ByteArray(0), failRequests = true).use { server ->
            val uri = server.url + "/unavailable.flac"
            db.trackDao().upsert(TrackEntity(sourceId = requireNotNull(sourceId), uri = uri, title = "Retry fixture"))
            val player = withContext(Dispatchers.Main) { PlaybackController(context) }.also { controller = it }
            // Preparing is intentionally paused: even this path used to schedule unconditional play().
            withContext(Dispatchers.Main) { player.setQueue(listOf(MediaItem.Builder().setMediaId(uri).setUri(uri).build())) }
            compose.waitUntil(30_000) { player.snapshot.value.errorMessage != null }
            withContext(Dispatchers.Main) { player.pause() }
            val requests = server.requests.get()
            kotlinx.coroutines.delay(1_250)
            assertFalse(player.snapshot.value.isPlaying)
            assertEquals("A cancelled retry must not reopen the transport", requests, server.requests.get())
        }
    }

    @Test fun remoteScannerReadsLargeFlacByRangeAndDoesNotRedownloadAbsentArtwork() = runBlocking {
        val bytes = fixture("unicode-nfd.flac").readBytes()
        RangeFixtureServer(bytes).use { server ->
            val config = RemoteSourceConfig(requireNotNull(sourceId), "webdav", "Range fixture", server.url)
            val scanner = RemoteMusicScanner(context, db)
            withContext(Dispatchers.IO) { scanner.scan(config, slowMode = false) { } }
            val uri = "webdav://${requireNotNull(sourceId)}/range.flac"
            val track = db.trackDao().findBySourceUri(requireNotNull(sourceId), uri)!!
            assertEquals("Đặng Thái Sơn", track.title)
            assertEquals("Hòa Minzy", track.artistName)
            assertEquals(hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION, track.metadataVersion)
            assertTrue("Must not download a 5 GiB music body for tags", server.audioBytes.get() < 4L * 1024 * 1024)
            val before = server.audioBytes.get()
            withContext(Dispatchers.IO) { scanner.scan(config, slowMode = false) { } }
            assertEquals("Unchanged file without artwork must be cached", before, server.audioBytes.get())
        }
    }
}

/** Local synthetic WebDAV endpoint, advertising a large sparse FLAC. */
private class RangeFixtureServer(private val prefix: ByteArray, private val failRequests: Boolean = false) : AutoCloseable {
    private val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
    val url = "http://127.0.0.1:${server.localPort}"
    val audioBytes = AtomicLong()
    val requests = AtomicLong()
    private val length = 5L * 1024 * 1024 * 1024
    @Volatile private var closed = false
    private val thread = Thread({
        while (!closed) try { server.accept().use { socket ->
            val input = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            val first = input.readLine() ?: return@use
            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                headers[line.substringBefore(':').lowercase()] = line.substringAfter(':').trim()
            }
            val bodyLength = headers["content-length"]?.toIntOrNull() ?: 0
            if (bodyLength > 0) {
                var remaining = bodyLength
                val buffer = CharArray(1024)
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size, remaining))
                    if (count < 0) break
                    remaining -= count
                }
            }
            requests.incrementAndGet()
            if (failRequests) {
                socket.getOutputStream().apply { write("HTTP/1.1 503 Service Unavailable\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray()); flush() }
            } else if (first.startsWith("PROPFIND")) {
                val xml = """<?xml version="1.0" encoding="utf-8"?><D:multistatus xmlns:D="DAV:"><D:response><D:href>/range.flac</D:href><D:propstat><D:prop><D:getcontentlength>$length</D:getcontentlength><D:getlastmodified>Tue, 03 Nov 2026 00:00:00 GMT</D:getlastmodified><D:resourcetype/></D:prop><D:status>HTTP/1.1 200 OK</D:status></D:propstat></D:response></D:multistatus>""".toByteArray()
                socket.getOutputStream().apply { write("HTTP/1.1 207 Multi-Status\r\nContent-Length: ${xml.size}\r\nContent-Type: application/xml\r\nConnection: close\r\n\r\n".toByteArray()); write(xml); flush() }
            } else {
                val range = headers["range"]?.removePrefix("bytes=") ?: "0-65535"
                val start = range.substringBefore('-').toLong()
                val end = minOf(range.substringAfter('-').toLong(), length - 1)
                val body = ByteArray((end - start + 1).toInt()) { i -> if (start + i < prefix.size) prefix[(start + i).toInt()] else 0 }
                audioBytes.addAndGet(body.size.toLong())
                socket.getOutputStream().apply { write("HTTP/1.1 206 Partial Content\r\nContent-Length: ${body.size}\r\nContent-Range: bytes $start-$end/$length\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
            }
        } } catch (error: Exception) { if (!closed) throw error }
    }, "metadata-range-fixture").apply { isDaemon = true; start() }
    override fun close() { closed = true; server.close(); thread.join(2_000) }
}
