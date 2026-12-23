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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.ConcurrentHashMap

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
        val turbo = context.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getString("scan_performance", "slow") == "turbo"
        // The album pass only waits on covers and the database now, so it can run wider.
        val parallelism = if (turbo) 6 else 2
        // One paged song listing replaces one getAlbum request per album where it is complete.
        onProgress(NavidromeSyncProgress(stage = "loading_songs", totalAlbums = remoteAlbums.size))
        val songsByAlbum = loadAllSongs(api, username, credentials, isPaused)
        // One query for what the library already holds, instead of one lookup per song.
        val existingByUri = database.trackDao().navidromeSourceTracks(sourceId).associateBy { it.uri }
        val artistIds = ConcurrentHashMap<String, Long>()
        suspend fun artistId(name: String): Long =
            artistIds[name] ?: database.libraryDao().upsertArtist(ArtistEntity(name = name)).also { artistIds[name] = it }
        // getLyricsBySongId is an OpenSubsonic extension; stop asking once the server shows it lacks it.
        val lyricsAvailable = AtomicBoolean(true)
        val pendingLyrics = java.util.concurrent.ConcurrentLinkedQueue<PendingLyrics>()
        val albumLimiter = Semaphore(parallelism)
        coroutineScope {
            remoteAlbums.withIndex().map { (albumIndex, album) -> async {
            albumLimiter.withPermit {
            while (isPaused()) delay(400)
            val albumTitle = album.name?.takeIf { it.isNotBlank() }
                ?: album.title?.takeIf { it.isNotBlank() }
                ?: album.album?.takeIf { it.isNotBlank() }
                ?: "Unknown album"
            report(NavidromeSyncProgress("syncing", albumIndex + 1, remoteAlbums.size, imported.get(), albumTitle, covers = coverCount.get(), lyrics = lyricCount.get()))
            val ownerId = album.artist?.let { artistId(it) }
            val albumId = database.libraryDao().upsertAlbum(AlbumEntity(title = albumTitle, artistId = ownerId, year = album.year))
            val listed = songsByAlbum[album.id]
            val songs = if (listed != null && album.songCount != null && listed.size == album.songCount) listed else {
                val detail = requireNotNull(api.album(username, credentials.token, credentials.salt, album.id).subsonicResponse) {
                    "Invalid response for album ${album.title}"
                }
                check(detail.status.equals("ok", true)) { detail.error?.message ?: "Could not load album $albumTitle" }
                detail.album.song
            }
            // Local albums are one per title, so two server albums with the same name share a local
            // album: the cover comes from this server album, never from another album's tracks.
            val needsCover = songs.any { existingByUri[NavidromeIdentity.uri(server, username, it.id)]?.artworkId == null }
            val artworkId = if (!needsCover) null else album.coverArt?.let { coverId ->
                runCatching {
                    val request = Request.Builder().url(navidromeCoverUrl(server, username, password, coverId)).build()
                    val bytes = NavidromeHttp.client.newCall(request).useCancellable { response ->
                        if (!response.isSuccessful) null else response.body?.byteStream()?.readBounded(MAX_COVER_BYTES)
                    } ?: return@runCatching null
                    val art = hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
                    database.artworkDao().upsert(art.save(context, bytes, art.mimeTypeOf(bytes)))
                        .also { coverCount.incrementAndGet() }
                }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; null }
            }
            val changed = ArrayList<TrackEntity>(songs.size)
            val seen = ArrayList<ScanSeenEntity>(songs.size)
            val moved = ArrayList<hires.vppdangngoan.vthiresaudio.core.database.TrackFolder>()
            for (track in songs) {
                while (isPaused()) delay(400)
                val trackTitle = track.title?.takeIf { it.isNotBlank() }
                    ?: track.name?.takeIf { it.isNotBlank() }
                    ?: track.path?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
                    ?: "Unknown track"
                val uri = NavidromeIdentity.uri(server, username, track.id)
                seen += ScanSeenEntity(sourceId, uri, generation)
                val existing = existingByUri[uri]
                val fingerprint = serverFingerprint(track, albumTitle, album.artist, album.year)
                val unchanged = existing != null && existing.sidecarFingerprint == fingerprint &&
                    existing.albumId == albumId && (existing.artworkId != null || artworkId == null) &&
                    existing.playCount >= (track.playCount ?: 0)
                val folderPath = track.path?.takeIf { '/' in it }?.let { hires.vppdangngoan.vthiresaudio.core.database.folderPathOf(it.substringBeforeLast('/')) }
                if (unchanged) {
                    // Rows from before folders had a path get it without counting as changed.
                    if (folderPath != null && existing.folderPath != folderPath)
                        moved += hires.vppdangngoan.vthiresaudio.core.database.TrackFolder(existing.id, folderPath.substringAfterLast('/').ifBlank { existing.folder }, folderPath)
                    imported.incrementAndGet(); continue
                }
                report(NavidromeSyncProgress("syncing", albumIndex + 1, remoteAlbums.size, imported.get(), albumTitle, trackTitle, coverCount.get(), lyricCount.get()))
                // Lyrics are looked up for new or changed files only, after every album is stored, so
                // the library fills at database speed instead of one lyric request per song. Until the
                // lookup is done the row carries a pending fingerprint, so an interrupted sync asks again.
                val fileChanged = existing == null || existing.sidecarFingerprint != fingerprint
                val wantsLyrics = existing?.lyricsId == null && fileChanged && lyricsAvailable.get()
                if (wantsLyrics) pendingLyrics += PendingLyrics(track.id, uri, fingerprint)
                val performer = track.artist ?: album.artist
                changed += TrackEntity(
                    id = existing?.id ?: 0,
                    sourceId = sourceId,
                    uri = uri,
                    title = trackTitle,
                    albumId = albumId,
                    artistId = performer?.let { artistId(it) },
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
                    artworkId = existing?.artworkId ?: artworkId,
                    lyricsId = existing?.lyricsId,
                    dateAdded = parseDate(track.created) ?: existing?.dateAdded ?: System.currentTimeMillis(),
                    lastPlayedAt = existing?.lastPlayedAt,
                    playCount = maxOf(existing?.playCount ?: 0, track.playCount ?: 0),
                    isFavorite = existing?.isFavorite ?: (track.starred != null),
                    favoriteAt = if (existing != null) existing.favoriteAt else track.starred?.let { System.currentTimeMillis() },
                    modifiedAt = parseDate(track.created) ?: 0,
                    scanGeneration = generation,
                    folder = track.path?.substringBeforeLast('/', "")?.substringAfterLast('/')?.ifBlank { null },
                    folderPath = folderPath,
                    qualityCategory = computeQualityCategory(
                        codec = track.suffix?.uppercase() ?: track.contentType?.substringAfter('/'),
                        bitDepth = track.bitDepth,
                        sampleRate = track.samplingRate,
                        bitrate = track.bitRate
                    ),
                    sidecarFingerprint = if (wantsLyrics) LYRICS_PENDING + fingerprint else fingerprint,
                )
                imported.incrementAndGet()
            }
            // One transaction per album: observers refresh once per album, not once per song.
            database.withTransaction {
                if (changed.isNotEmpty()) database.trackDao().upsertAll(changed, preserveUserData = true)
                if (moved.isNotEmpty()) database.trackDao().updateFolders(moved)
                database.trackDao().recordSeenBatch(seen)
            }
            }
            } }.awaitAll()
        }
        database.trackDao().deleteNotSeen(sourceId, generation)
        database.trackDao().clearSeen(sourceId)
        if (pendingLyrics.isNotEmpty()) {
            val queue = pendingLyrics.toList()
            var done = 0
            report(NavidromeSyncProgress("lyrics", 0, queue.size, imported.get(), covers = coverCount.get(), lyrics = lyricCount.get()), force = true)
            // A fixed set of workers keeps requests in flight without waiting for the slowest one of a
            // batch; their answers are written in batches as they arrive.
            val answers = kotlinx.coroutines.channels.Channel<Pair<PendingLyrics, LyricsLookup>>(LYRICS_BATCH * 2)
            val next = AtomicInteger(0)
            suspend fun store(results: List<Pair<PendingLyrics, LyricsLookup>>) {
                // One transaction per batch: the lyric rows and their links land together.
                database.withTransaction {
                    for ((pending, result) in results) {
                        val lyricsId = when (result) {
                            LyricsLookup.Failed -> continue
                            LyricsLookup.None -> null
                            is LyricsLookup.Found -> database.lyricsDao().upsert(
                                hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = pending.uri, content = result.content, updatedAt = System.currentTimeMillis())
                            ).also { lyricCount.incrementAndGet() }
                        }
                        database.trackDao().finishPendingLyrics(sourceId, pending.uri, LYRICS_PENDING + pending.fingerprint, pending.fingerprint, lyricsId)
                    }
                }
                done += results.size
                report(NavidromeSyncProgress("lyrics", done, queue.size, imported.get(), covers = coverCount.get(), lyrics = lyricCount.get()))
            }
            coroutineScope {
                launch {
                    try {
                        coroutineScope {
                            repeat(if (turbo) 8 else 4) {
                                launch {
                                    while (true) {
                                        val pending = queue.getOrNull(next.getAndIncrement()) ?: break
                                        while (isPaused()) delay(400)
                                        val result = if (lyricsAvailable.get()) lookupLyrics(api, username, credentials, pending.songId, lyricsAvailable) else LyricsLookup.None
                                        answers.send(pending to result)
                                    }
                                }
                            }
                        }
                    } finally { answers.close() }
                }
                val batch = ArrayList<Pair<PendingLyrics, LyricsLookup>>(LYRICS_BATCH)
                for (answer in answers) {
                    batch += answer
                    if (batch.size == LYRICS_BATCH) { store(batch.toList()); batch.clear() }
                }
                if (batch.isNotEmpty()) store(batch)
            }
        }
        hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.afterWrites {
            database.musicSourceDao().cleanupOrphans()
            hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.prune(context, database.artworkDao().storedPaths())
        }
        onProgress(NavidromeSyncProgress("complete", remoteAlbums.size, remoteAlbums.size, imported.get(), covers = coverCount.get(), lyrics = lyricCount.get()))
        return imported.get()
    }

    /**
     * Every song of the server through paged search3, grouped by album id. Empty when the server
     * does not support the empty "match all" query or pages inconsistently; callers then fall back
     * to one getAlbum per album.
     */
    private suspend fun loadAllSongs(api: NavidromeApi, username: String, credentials: SubsonicCredentials, isPaused: suspend () -> Boolean): Map<String, List<Child>> = runCatching {
        val songs = ArrayList<Child>()
        val ids = HashSet<String>()
        var offset = 0
        while (offset < MAX_LISTED_SONGS) {
            while (isPaused()) delay(400)
            val response = api.searchSongs(username, credentials.token, credentials.salt, songCount = SONG_PAGE, songOffset = offset).subsonicResponse
                ?: return@runCatching emptyMap()
            if (!response.status.equals("ok", true)) return@runCatching emptyMap()
            val page = response.searchResult3.song
            // Duplicate IDs make album completeness unreliable. Fall back to album details.
            for (song in page) if (!ids.add(song.id)) return@runCatching emptyMap()
            songs += page
            if (page.size < SONG_PAGE) break
            offset += page.size
        }
        songs.mapNotNull { song -> song.albumId?.let { it to song } }.groupBy({ it.first }, { it.second })
    }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; emptyMap() }

    /** What the server says about a file; when it is unchanged the stored row is left as it is. */
    private fun serverFingerprint(track: Child, albumTitle: String, albumArtist: String?, albumYear: Int?): String {
        val text = listOf(
            track.title, track.name, track.path, track.artist, albumTitle, albumArtist, track.genre, track.year ?: albumYear, track.track,
            track.discNumber, track.duration, track.suffix, track.contentType, track.bitRate, track.samplingRate,
            track.bitDepth, track.channelCount, track.size, track.created,
        ).joinToString("\u0001") { it?.toString().orEmpty() }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return "nd1:" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private class PendingLyrics(val songId: String, val uri: String, val fingerprint: String)

    private sealed interface LyricsLookup {
        /** The server answered: no lyrics for this song (or no lyrics endpoint at all). */
        data object None : LyricsLookup
        /** Network or server trouble: the song stays pending and is asked again next sync. */
        data object Failed : LyricsLookup
        class Found(val content: String) : LyricsLookup
    }

    private suspend fun lookupLyrics(api: NavidromeApi, username: String, credentials: SubsonicCredentials, songId: String, available: AtomicBoolean): LyricsLookup = runCatching {
        val response = api.lyricsBySongId(username, credentials.token, credentials.salt, songId).subsonicResponse ?: return@runCatching LyricsLookup.Failed
        if (!response.status.equals("ok", true)) {
            // A generic error (code 0) for this endpoint means the server does not implement it.
            if (response.error?.code == 0) { available.set(false); return@runCatching LyricsLookup.None }
            return@runCatching LyricsLookup.Failed
        }
        val lyrics = response.lyricsList.structuredLyrics.firstOrNull { it.synced && it.line.isNotEmpty() }
            ?: response.lyricsList.structuredLyrics.firstOrNull { it.line.isNotEmpty() }
            ?: return@runCatching LyricsLookup.None
        val content = if (lyrics.synced) lyrics.line.joinToString("\n") { line ->
            val ms = line.start ?: 0L
            "[%02d:%02d.%02d]%s".format(ms / 60_000, ms / 1_000 % 60, ms % 1_000 / 10, line.value)
        } else lyrics.line.joinToString("\n") { it.value }
        if (content.isBlank()) LyricsLookup.None else LyricsLookup.Found(content)
    }.getOrElse {
        if (it is kotlinx.coroutines.CancellationException) throw it
        if (it is retrofit2.HttpException && it.code() == 404) { available.set(false); LyricsLookup.None } else LyricsLookup.Failed
    }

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
            const val SONG_PAGE = 500
            const val MAX_LISTED_SONGS = 2_000_000
            const val LYRICS_BATCH = 64
            /** Prefix of a stored fingerprint whose lyric lookup has not finished yet. */
            const val LYRICS_PENDING = "lp:"
            
            fun computeQualityCategory(codec: String?, bitDepth: Int?, sampleRate: Int?, bitrate: Int?): String {
                return hires.vppdangngoan.vthiresaudio.core.model.audioQuality(codec, bitDepth, sampleRate)
            }
        }
}
