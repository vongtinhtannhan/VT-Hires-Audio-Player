package hires.vppdangngoan.vthiresaudio.source.navidrome

import hires.vppdangngoan.vthiresaudio.core.database.AlbumEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtistEntity
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.ScanSeenEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import okhttp3.Request
import androidx.room.withTransaction
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class NavidromeSyncProgress(
    val stage: String,
    val albumIndex: Int = 0,
    val totalAlbums: Int = 0,
    val importedTracks: Int = 0,
    val currentAlbum: String = "",
    val currentTrack: String = "",
    val covers: Int = 0,
    val lyrics: Int = 0,
)

class NavidromeSyncRepository(private val database: MusicDatabase, private val context: android.content.Context,
    private val createApi: (String) -> NavidromeApi = { NavidromeClient(it).api }) {
    suspend fun sync(server: String, username: String, password: String, isPaused: suspend () -> Boolean = { false }, onProgress: suspend (NavidromeSyncProgress) -> Unit = {}): Int {
        val credentials = subsonicCredentials(password)
        val api = createApi(server)
        onProgress(NavidromeSyncProgress(stage = "connecting"))
        val ping = requireNotNull(api.ping(username, credentials.token, credentials.salt).subsonicResponse) {
            "Invalid Subsonic response from server"
        }
        check(ping.status.equals("ok", true)) { ping.error?.message ?: "Navidrome authentication failed" }
        val sourceId = bindNavidromeSource(context, database, server, username)
        val generation = System.currentTimeMillis()
        database.trackDao().clearSeen(sourceId)
        val imported = AtomicInteger(0)
        val coverCount = AtomicInteger(0)
        val lyricCount = AtomicInteger(0)
        val lastProgressAt = AtomicLong(0L)
        suspend fun report(progress: NavidromeSyncProgress, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (force || now - lastProgressAt.get() >= 350L) {
                lastProgressAt.set(now)
                onProgress(progress)
            }
        }
        var offset = 0
        val pageSize = 500
        var received: Int
        val remoteAlbums = mutableListOf<Child>()
        do {
        onProgress(NavidromeSyncProgress(stage = "loading_albums", importedTracks = imported.get()))
        val albumResponse = requireNotNull(api.albums(username, credentials.token, credentials.salt, size = pageSize, offset = offset).subsonicResponse) { "Invalid album response from server" }
        check(albumResponse.status.equals("ok", true)) { albumResponse.error?.message ?: "Could not load Navidrome albums" }
        val albumPage = albumResponse.albumList2.album
        received = albumPage.size
        remoteAlbums += albumPage
        offset += albumPage.size
        } while (received == pageSize)
        check(!hires.vppdangngoan.vthiresaudio.core.database.isSuspiciousEmptyScan(remoteAlbums.size, database.musicSourceDao().countTracks(sourceId))) {
            "Máy chủ không trả về album nào; giữ nguyên thư viện hiện có. Xoá nguồn nếu đây là chủ ý."
        }
        val parallelism = if (context.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getString("scan_performance", "slow") == "turbo") 4 else 1
        val albumLimiter = Semaphore(parallelism)
        coroutineScope {
            remoteAlbums.withIndex().chunked(parallelism).forEach { batch ->
            batch.map { (albumIndex, album) -> async {
            albumLimiter.withPermit {
            while (isPaused()) delay(400)
            val albumTitle = album.name?.takeIf { it.isNotBlank() }
                ?: album.title?.takeIf { it.isNotBlank() }
                ?: album.album?.takeIf { it.isNotBlank() }
                ?: "Unknown album"
            onProgress(NavidromeSyncProgress("syncing", albumIndex + 1, remoteAlbums.size, imported.get(), albumTitle, covers = coverCount.get(), lyrics = lyricCount.get()))
            val artistId = album.artist?.let { database.libraryDao().upsertArtist(ArtistEntity(name = it)) }
            val albumId = database.libraryDao().upsertAlbum(AlbumEntity(title = albumTitle, artistId = artistId, year = album.year))
            val existingArtworkId = database.trackDao().findFirstArtworkId(albumId)
            val artworkId = existingArtworkId ?: album.coverArt?.let { coverId ->
                runCatching {
                    val request = Request.Builder().url(navidromeCoverUrl(server, username, password, coverId)).build()
                    val bytes = NavidromeHttp.client.newCall(request).useCancellable { response ->
                        if (!response.isSuccessful) null else response.body?.byteStream()?.readBounded(MAX_COVER_BYTES)
                    } ?: return@runCatching null
                    database.artworkDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.save(context, bytes, "image/jpeg"))
                        .also { coverCount.incrementAndGet() }

                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
            }
            val detail = requireNotNull(api.album(username, credentials.token, credentials.salt, album.id).subsonicResponse) {
                "Invalid response for album ${album.title}"
            }
            check(detail.status.equals("ok", true)) { detail.error?.message ?: "Could not load album $albumTitle" }
            detail.album.song.forEach { track ->
                while (isPaused()) delay(400)
                val trackTitle = track.title?.takeIf { it.isNotBlank() }
                    ?: track.name?.takeIf { it.isNotBlank() }
                    ?: track.path?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                    ?: "Unknown track"
                val performer = track.artist ?: album.artist
                val performerId = performer?.let { database.libraryDao().upsertArtist(ArtistEntity(name = it)) }
                val uri = NavidromeIdentity.uri(server, username, track.id)
                database.trackDao().recordSeen(ScanSeenEntity(sourceId, uri, generation))
                val existing = database.trackDao().findBySourceUri(sourceId, uri)
                report(NavidromeSyncProgress("syncing", albumIndex + 1, remoteAlbums.size, imported.get(), albumTitle, trackTitle, coverCount.get(), lyricCount.get()))
                val downloadedLyrics = if (existing?.lyricsId == null) fetchLyrics(api, username, credentials, track.id, uri) else null
                if (downloadedLyrics != null) lyricCount.incrementAndGet()
                val lyricsId = existing?.lyricsId ?: downloadedLyrics
                database.trackDao().upsert(TrackEntity(
                    id = existing?.id ?: 0,
                    sourceId = sourceId,
                    uri = uri,
                    title = trackTitle,
                    albumId = albumId,
                    artistId = performerId,
                    artistName = performer,
                    albumArtist = album.artist ?: track.artist,
                    genre = track.genre,
                    year = track.year ?: album.year,
                    trackNumber = track.track,
                    discNumber = track.discNumber,
                    durationMs = track.duration?.times(1000L),
                    codec = track.suffix?.uppercase() ?: track.contentType?.substringAfter('/'),
                    bitrate = track.bitRate,
                    sampleRate = track.samplingRate,
                    bitDepth = track.bitDepth,
                    channels = track.channelCount,
                    fileSize = track.size,
                    artworkId = artworkId ?: existing?.artworkId,
                    lyricsId = lyricsId,
                    dateAdded = parseDate(track.created) ?: existing?.dateAdded ?: System.currentTimeMillis(),
                    lastPlayedAt = existing?.lastPlayedAt,
                    playCount = maxOf(existing?.playCount ?: 0, track.playCount ?: 0),
                    isFavorite = existing?.isFavorite ?: (track.starred != null),
                    favoriteAt = if (existing != null) existing.favoriteAt else track.starred?.let { System.currentTimeMillis() },
                    modifiedAt = parseDate(track.created) ?: 0,
                    scanGeneration = generation,
                    folder = track.path?.substringBeforeLast('/', "")?.substringAfterLast('/')?.ifBlank { null },
                    qualityCategory = computeQualityCategory(
                        codec = track.suffix?.uppercase() ?: track.contentType?.substringAfter('/'),
                        bitDepth = track.bitDepth,
                        sampleRate = track.samplingRate,
                        bitrate = track.bitRate
                    )
                ))
                imported.incrementAndGet()
            }
            }
            } }.awaitAll()
            }
        }
        database.trackDao().deleteNotSeen(sourceId, generation)
        database.trackDao().clearSeen(sourceId)
        hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.afterWrites {
            database.musicSourceDao().cleanupOrphans()
            hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.prune(context, database.artworkDao().storedPaths())
        }
        onProgress(NavidromeSyncProgress("complete", remoteAlbums.size, remoteAlbums.size, imported.get(), covers = coverCount.get(), lyrics = lyricCount.get()))
        return imported.get()
    }

    private suspend fun fetchLyrics(api: NavidromeApi, username: String, credentials: SubsonicCredentials, songId: String, uri: String): Long? = runCatching {
        val response = api.lyricsBySongId(username, credentials.token, credentials.salt, songId).subsonicResponse ?: return@runCatching null
        if (!response.status.equals("ok", true)) return@runCatching null
        val lyrics = response.lyricsList.structuredLyrics.firstOrNull { it.synced && it.line.isNotEmpty() }
            ?: response.lyricsList.structuredLyrics.firstOrNull { it.line.isNotEmpty() }
            ?: return@runCatching null
        val content = if (lyrics.synced) lyrics.line.joinToString("\n") { line ->
            val ms = line.start ?: 0L
            "[%02d:%02d.%02d]%s".format(ms / 60_000, ms / 1_000 % 60, ms % 1_000 / 10, line.value)
        } else lyrics.line.joinToString("\n") { it.value }
        if (content.isBlank()) null else database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = uri, content = content, updatedAt = System.currentTimeMillis()))
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }

    private fun parseDate(value: String?): Long? {
        val normalized = value
            ?.trim()
            ?.replace(Regex("(\\.\\d{3})\\d+(?=Z|[+-]\\d{2}:?\\d{2}$)"), "$1")
            ?.takeIf(String::isNotEmpty)
            ?: return null
        val patterns = if ('.' in normalized) {
            listOf("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ss.SSS")
        } else {
            listOf("yyyy-MM-dd'T'HH:mm:ssXXX", "yyyy-MM-dd'T'HH:mm:ss")
        }
        return patterns.firstNotNullOfOrNull { pattern ->
            runCatching {
                java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                    isLenient = false
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(normalized)?.time
            }.getOrNull()
        }
    }

    private fun java.io.InputStream.readBounded(limit: Int): ByteArray? = use { input ->
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > limit) return null
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    }

        private companion object { 
            const val MAX_COVER_BYTES = 32 * 1024 * 1024 
            
            fun computeQualityCategory(codec: String?, bitDepth: Int?, sampleRate: Int?, bitrate: Int?): String {
                return hires.vppdangngoan.vthiresaudio.core.model.audioQuality(codec, bitDepth, sampleRate)
            }
        }
}
