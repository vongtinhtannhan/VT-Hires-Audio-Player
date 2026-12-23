package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import hires.vppdangngoan.vthiresaudio.core.model.PLAYABLE_AUDIO_EXTENSIONS
import hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel
import hires.vppdangngoan.vthiresaudio.core.model.audioQuality
import android.net.Uri
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import java.io.File
import java.io.InputStream
import java.io.IOException
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import jcifs.CIFSContext
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.w3c.dom.Element
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import java.util.concurrent.TimeUnit
import java.util.Properties

data class RemoteEntry(val path: String, val size: Long, val directory: Boolean, val modified: Long = 0)
data class RemoteScanProgress(val scanned: Int, val total: Int, val imported: Int, val skipped: Int, val current: String)

private interface RemoteClient : AutoCloseable {
    fun list(): List<RemoteEntry>
    fun range(path: String, offset: Long, length: Int): ByteArray
    fun open(path: String): InputStream
    override fun close() = Unit
}

class RemoteMusicScanner(private val context: Context, private val database: MusicDatabase) {

    fun download(config: RemoteSourceConfig, trackUri: String, target: File, maxBytes: Long = Long.MAX_VALUE) {
        val path = trackUri.substringAfter("://").substringAfter('/')
        client(config).use { remote ->
            hires.vppdangngoan.vthiresaudio.source.navidrome.writeCacheFile(target, maxBytes) { remote.open(path) }
        }
    }

    suspend fun test(config: RemoteSourceConfig): String = client(config).use { remote ->
        require(config.server.isNotBlank()) { "Thiếu máy chủ hoặc địa chỉ IP" }
        if (config.type.equals("smb", true)) require(config.share.isNotBlank()) { "Thiếu tên Share SMB" }
        val entries = remote.list()
        val files = entries.count { !it.directory }
        val folders = entries.count { it.directory }
        // Xem UNSUPPORTED_FORMATS bên dưới: các định dạng này được bỏ qua kèm log thay vì import.
        val audioExtensions = PLAYABLE_AUDIO_EXTENSIONS
        val skippedUnsupported = entries.count { !it.directory && it.path.substringAfterLast('.', "").lowercase() in UNSUPPORTED_FORMATS }
        if (skippedUnsupported > 0) DiagnosticLog.record(context, "remote-scan", "Bỏ qua $skippedUnsupported file định dạng chưa được hỗ trợ (${UNSUPPORTED_FORMATS.joinToString()})")
        val audioEntries = entries.filter { !it.directory && it.path.substringAfterLast('.', "").lowercase() in audioExtensions }
        val extensions = audioEntries.groupingBy { it.path.substringAfterLast('.', "").lowercase() }.eachCount()
            .entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key.uppercase()}=${it.value}" }
        val samples = audioEntries.take(3).joinToString(" | ") { it.path }
        buildString {
            append("${config.type.uppercase()} kết nối thành công\n")
            if (config.type.equals("smb", true)) append("Share: ${config.share}\n")
            append("Thư mục: $folders · File: $files\n")
            append("Audio nhận diện: ${audioEntries.size}")
            if (extensions.isNotBlank()) append(" ($extensions)")
            if (samples.isNotBlank()) append("\nMẫu: $samples")
            if (audioEntries.isEmpty()) append("\nKhông tìm thấy định dạng audio được hỗ trợ")
        }
    }

    suspend fun directories(config: RemoteSourceConfig): List<String> = when (config.type.lowercase()) {
        "webdav" -> WebDavClient(context, config).use { it.rootFolders() }
        else -> client(config).use { remote -> remote.list().filter { it.directory }.map { it.path }.distinct().sorted() }
    }

    suspend fun smbRootFolders(config: RemoteSourceConfig): List<String> {
        require(config.type.equals("smb", true)) { "Nguồn không phải SMB" }
        return SmbRemoteClient(context, config.copy(share = "", path = "")).use { it.rootFolders() }
    }

    suspend fun scan(config: RemoteSourceConfig, slowMode: Boolean = true, isPaused: suspend () -> Boolean = { false }, progress: suspend (RemoteScanProgress) -> Unit): Int {
        val audioExtensions = PLAYABLE_AUDIO_EXTENSIONS
        return client(config).use { remote ->
            val generation = System.currentTimeMillis()
            database.trackDao().clearSeen(config.sourceId)
            // Two queries up front replace two per file: what the library knows about this source and
            // which of its covers can still be shown.
            val known = database.trackDao().scanSnapshot(config.sourceId).associateBy { it.uri }
            val readableArtwork = database.artworkDao().filesForSource(config.sourceId).filter { it.isReadable() }.mapTo(HashSet()) { it.id }
            val knownUris = known.keys.toSet()
            val entries = remote.list()
            val audio = entries.filter { !it.directory && it.path.substringAfterLast('.', "").lowercase() in audioExtensions }
            // An unmounted NAS volume lists successfully but empty; never treat that as deletion.
            check(!isSuspiciousEmptyScan(audio.size, database.musicSourceDao().countTracks(config.sourceId))) {
                "Nguồn không trả về bài hát nào; giữ nguyên thư viện hiện có. Xoá nguồn nếu đây là chủ ý."
            }
            // Large SMB libraries must be indexed from directory metadata first; downloading
            // every track just to extract artwork would make a scan appear stuck for hours.
            val bulkMode = false // Every library size receives bounded range-based metadata reads.
            DiagnosticLog.record(context, "remote-scan", "source=${config.sourceId} type=${config.type} entries=${entries.size} audio=${audio.size} bulk=$bulkMode")
            val byLowerPath = entries.associateBy { it.path.lowercase(Locale.ROOT) }
            val sidecarFolders = entries.filter { !it.directory && it.path.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("lrc", "jpg", "jpeg", "png", "webp") }
                .groupBy { it.path.substringBeforeLast('/', "") }.mapValues { (_, files) ->
                    java.security.MessageDigest.getInstance("SHA-256").digest(files.sortedBy { it.path }.joinToString("|") { "${it.path}:${it.size}:${it.modified}" }.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
                }
            val unknownSidecarFolders = entries.filter { !it.directory && it.modified <= 0 && it.path.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("lrc", "jpg", "jpeg", "png", "webp") }
                .mapTo(hashSetOf()) { it.path.substringBeforeLast('/', "") }
            var imported = 0
            var skipped = 0
            val scanStartedAt = android.os.SystemClock.elapsedRealtime()
            suspend fun reportProgress(index: Int, current: String) {
                val completed = index + 1
                val rate = scanRateText(completed, audio.size, android.os.SystemClock.elapsedRealtime() - scanStartedAt)
                val detail = if (rate.isEmpty()) current else "$current · $rate"
                progress(RemoteScanProgress(completed, audio.size, imported, skipped, detail))
            }
            // Each write re-runs every observed query, so rows and "seen" markers go in batches.
            val pendingTracks = mutableListOf<TrackEntity>()
            val pendingSeen = mutableListOf<ScanSeenEntity>()
            suspend fun flushPending() {
                if (pendingTracks.isNotEmpty()) {
                    // Songs wait here while others are read: play counts and favourites changed meanwhile must win.
                    database.trackDao().upsertAll(pendingTracks.toList(), preserveUserData = true); pendingTracks.clear()
                }
                if (pendingSeen.isNotEmpty()) { database.trackDao().recordSeenBatch(pendingSeen.toList()); pendingSeen.clear() }
            }
            audio.forEachIndexed { index, entry ->
                if (pendingTracks.size + pendingSeen.size >= 100) flushPending()
                while (isPaused()) delay(400)
                val uri = "${config.type.lowercase()}://${config.sourceId}/${entry.path.trimStart('/')}"
                pendingSeen += ScanSeenEntity(config.sourceId, uri, generation)
                val stored = known[uri]
                var ancestor = entry.path.substringBeforeLast('/', "")
                var unknownSidecars = false
                val fingerprintText = buildString {
                    while (true) {
                        if (ancestor in unknownSidecarFolders) unknownSidecars = true
                        append(sidecarFolders[ancestor].orEmpty()).append('|')
                        if (ancestor.isBlank()) break
                        ancestor = ancestor.substringBeforeLast('/', "")
                    }
                }
                val fingerprint = fingerprintText.takeUnless { unknownSidecars }
                if (stored != null && stored.matchesScanFingerprint(entry.size, entry.modified, fingerprint) &&
                    (stored.artworkId == null || stored.artworkId in readableArtwork)) {
                    skipped++
                    reportProgress(index, entry.path.substringAfterLast('/'))
                    return@forEachIndexed
                }
                val existing = if (stored == null) null else database.trackDao().findBySourceUri(config.sourceId, uri)
                // Rest only before real network reads; unchanged files above cost no sleep.
                if (slowMode && !bulkMode) delay(35)
                val job = currentCoroutineContext()[kotlinx.coroutines.Job]
                val data = RangeMetadataSource(entry.size, { job?.ensureActive() }) { offset, count -> remote.range(entry.path, offset, count) }
                try {
                    val retriever = MediaMetadataRetriever()
                    try {
                        val tags = hires.vppdangngoan.vthiresaudio.core.common.Id3TextReader.read { offset, count ->
                            val bytes = ByteArray(count)
                            var used = 0
                            while (used < count) {
                                val n = data.readAt(offset + used, bytes, used, count - used)
                                if (n <= 0) break
                                used += n
                            }
                            bytes.copyOf(used)
                        }
                        fun meta(key: Int) = tags[key] ?: retriever.meta(key)
                        retriever.setDataSource(data.borrowed())
                        val audioFormat = readAudioFormat(data)
                        val artistName = meta(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                        val albumArtist = meta(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: artistName
                        val artistId = artistName?.let { database.libraryDao().upsertArtist(ArtistEntity(name = it)) }
                        val year = meta(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull()
                        val ownerId = albumArtist?.let { database.libraryDao().upsertArtist(ArtistEntity(name = it)) }
                        val albumId = meta(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { database.libraryDao().upsertAlbum(AlbumEntity(title = it, artistId = ownerId, year = year)) }
                        val folder = entry.path.substringBeforeLast('/', "")
                        val base = entry.path.substringAfterLast('/').substringBeforeLast('.')
                        val sidecar = byLowerPath["${if (folder.isBlank()) "" else "$folder/"}$base.lrc".lowercase()]
                        val lyricsId = sidecar?.let { lyric -> runCatching {
                            hires.vppdangngoan.vthiresaudio.core.common.BoundedLyricsReader.read(remote.open(lyric.path))
                        }.getOrElse { error ->
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            DiagnosticLog.record(context, "remote-lyrics", error)
                            null
                        } }
                            ?.takeIf(String::isNotBlank)?.let { database.lyricsDao().upsert(LyricsEntity(uri = uri, content = it, updatedAt = System.currentTimeMillis())) }
                        val coverNames = setOf(
                            "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
                            "folder.jpg", "folder.jpeg", "folder.png", "folder.webp",
                            "front.jpg", "front.jpeg", "front.png", "front.webp",
                            "albumart.jpg", "albumart.jpeg", "albumart.png", "albumart.webp",
                            "albumartsmall.jpg", "albumartlarge.jpg", "artwork.jpg", "artwork.jpeg",
                            "artwork.png", "artwork.webp", "thumbnail.jpg", "thumbnail.png",
                            "poster.jpg", "poster.png",
                        )
                        val folderCover = coverNames.asSequence().mapNotNull { name ->
                            var current = folder
                            while (true) {
                                val candidate = byLowerPath["${if (current.isBlank()) "" else "$current/"}$name".lowercase(Locale.ROOT)]
                                if (candidate != null) return@mapNotNull candidate
                                if (current.isBlank()) break
                                current = current.substringBeforeLast('/', "")
                            }
                            null
                        }.firstOrNull()
                        // Keep large embedded art; ArtworkFileStore downsamples and compresses it.
                        // Album art is optional: an unreadable or undecodable cover must not cost the
                        // track its tags, so every step here fails soft and keeps the previous cover.
                        val artworkId = runCatching {
                            val coverBytes = retriever.embeddedPicture
                                ?: (if (entry.path.substringAfterLast('.').lowercase(Locale.ROOT) in setOf("ogg", "opus")) runCatching { remote.open(entry.path).use { input -> hires.vppdangngoan.vthiresaudio.core.common.OggArtworkReader.read(input) { android.util.Base64.decode(it, android.util.Base64.DEFAULT) } } }.getOrNull() else null)
                                ?: folderCover?.let { cover -> remote.open(cover.path).use { it.readBytesLimited(MAX_ARTWORK_BYTES) } }
                            coverBytes?.let { database.artworkDao().upsert(ArtworkFileStore.save(context, it, ArtworkFileStore.mimeTypeOf(it))) }
                        }.getOrElse { error ->
                            if (error is kotlinx.coroutines.CancellationException) throw error
                            DiagnosticLog.record(context, "remote-artwork", error)
                            null
                        } // null keeps the cover the row has when it is written
                        pendingTracks += TrackEntity(
                            id = existing?.id ?: 0, sourceId = config.sourceId, uri = uri,
                            title = meta(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: base,
                            albumId = albumId, artistId = artistId, artistName = artistName, albumArtist = albumArtist,
                            genre = meta(MediaMetadataRetriever.METADATA_KEY_GENRE), year = year,
                            trackNumber = meta(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                            discNumber = meta(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                            durationMs = meta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                            codec = audioCodecLabel(entry.path.substringAfterLast('.'), audioFormat?.getString(MediaFormat.KEY_MIME)),
                            bitrate = audioFormat.intOrNull(MediaFormat.KEY_BIT_RATE)?.div(1000) ?: meta(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000),
                            sampleRate = audioFormat.intOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: meta(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull(),
                            bitDepth = audioFormat.intOrNull("bits-per-sample") ?: meta(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull(),
                            channels = audioFormat.intOrNull(MediaFormat.KEY_CHANNEL_COUNT),
                            qualityCategory = audioQuality(audioCodecLabel(entry.path.substringAfterLast('.'), audioFormat?.getString(MediaFormat.KEY_MIME)),
                                audioFormat.intOrNull("bits-per-sample") ?: meta(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull(),
                                audioFormat.intOrNull(MediaFormat.KEY_SAMPLE_RATE) ?: meta(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull()),
                            fileSize = entry.size, artworkId = artworkId, lyricsId = lyricsId,
                            dateAdded = existing?.dateAdded ?: entry.modified.takeIf { it > 0 } ?: System.currentTimeMillis(),
                            lastPlayedAt = existing?.lastPlayedAt, playCount = existing?.playCount ?: 0, isFavorite = existing?.isFavorite ?: false, favoriteAt = existing?.favoriteAt,
                            modifiedAt = entry.modified, scanGeneration = generation, folder = folder.substringAfterLast('/').ifBlank { null },
                            metadataVersion = if (data.budgetExceeded) 0 else hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION,
                            sidecarFingerprint = fingerprint,
                        )
                        imported++
                        reportProgress(index, entry.path.substringAfterLast('/'))
                    } finally { retriever.release() }
                } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                catch (error: Exception) {
                    DiagnosticLog.record(context, "remote-metadata", error)
                    // Retain playable indexing and retry enrichment on the next scan.
                    val fallback = existing ?: TrackEntity(sourceId = config.sourceId, uri = uri,
                        title = entry.path.substringAfterLast('/').substringBeforeLast('.'),
                        codec = entry.path.substringAfterLast('.').uppercase(Locale.ROOT),
                        folder = entry.path.substringBeforeLast('/', "").substringAfterLast('/').ifBlank { null })
                    pendingTracks += fallback.copy(artworkId = null, lyricsId = null, fileSize = entry.size, modifiedAt = entry.modified,
                        scanGeneration = generation, metadataVersion = 0, sidecarFingerprint = fingerprint)
                    imported++
                    reportProgress(index, entry.path.substringAfterLast('/'))
                } finally { data.close() }
            }
            flushPending()
            val relinked = database.trackDao().relinkMovedTracks(config.sourceId, generation, knownUris)
            if (relinked > 0) DiagnosticLog.record(context, "remote-scan", "$relinked moved/renamed files kept their history and playlists")
            database.trackDao().deleteNotSeen(config.sourceId, generation)
            database.trackDao().clearSeen(config.sourceId)
            LibraryMutationGate.afterWrites {
                database.musicSourceDao().cleanupOrphans()
                ArtworkFileStore.prune(context, database.artworkDao().storedPaths())
            }
            progress(RemoteScanProgress(audio.size, audio.size, imported, skipped, ""))
            DiagnosticLog.record(context, "remote-scan", "source=${config.sourceId} complete imported=$imported skipped=$skipped")
            imported
        }
    }

    private fun client(config: RemoteSourceConfig): RemoteClient = when (config.type.lowercase()) {
        "webdav" -> WebDavClient(context, config)
        "smb" -> SmbRemoteClient(context, config)
        else -> error("Nguồn không được hỗ trợ: ${config.type}")
    }

    private fun MediaMetadataRetriever.meta(key: Int) = extractMetadata(key)?.takeIf { it.isNotBlank() }
    private fun readAudioFormat(data: android.media.MediaDataSource): MediaFormat? = runCatching {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(data.borrowed())
            (0 until extractor.trackCount).asSequence().map { extractor.getTrackFormat(it) }.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally { extractor.release() }
    }.getOrNull()
    private fun MediaFormat?.intOrNull(key: String): Int? = this?.takeIf { it.containsKey(key) }?.getInteger(key)
    private fun InputStream.readBytesLimited(limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(16 * 1024); var total = 0
        while (total < limit) { val read = read(buffer, 0, minOf(buffer.size, limit - total)); if (read <= 0) break; out.write(buffer, 0, read); total += read }
        if (total == limit && read() >= 0) return null
        return out.toByteArray()
    }

    private companion object {
        const val MAX_ARTWORK_BYTES = 32 * 1024 * 1024
        /** Định dạng quét thấy nhưng ExoPlayer chưa decode được — bỏ qua kèm log thay vì import rồi lỗi phát. */
        val UNSUPPORTED_FORMATS = setOf("dsf", "dff", "ape", "wma", "aiff", "aif")
    }
}

/** "0.4 bài/giây · còn 25p"; empty during the first second, when a rate would be a guess. */
internal fun scanRateText(completed: Int, total: Int, elapsedMs: Long): String {
    if (elapsedMs < 1_000 || completed <= 0) return ""
    val perSecond = completed * 1000.0 / elapsedMs
    val rate = if (perSecond >= 10) "%.0f".format(Locale.ROOT, perSecond) else "%.1f".format(Locale.ROOT, perSecond)
    val seconds = ((total - completed) / perSecond).toLong()
    val left = when {
        seconds <= 0 -> ""
        seconds >= 3600 -> " · còn ${seconds / 3600}g ${(seconds % 3600) / 60}p"
        seconds >= 60 -> " · còn ${seconds / 60}p"
        else -> " · còn ${seconds}s"
    }
    return "$rate bài/giây$left"
}

private class WebDavClient(private val appContext: Context, private val config: RemoteSourceConfig) : RemoteClient {
    private val base = normalizeBase(config.server, config.path)
    // Pinned certificate (if the user trusted one) and no redirect to another origin: see WebDavTls.
    private val http = hires.vppdangngoan.vthiresaudio.core.common.WebDavTls.hardened(
        appContext, base.toHttpUrl(),
        OkHttpClient.Builder()
            .followRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS),
    ).build()
    // callTimeout also covers the response body, so whole-file reads must not inherit it.
    private val downloadHttp = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
    private val auth = Credentials.basic(config.username, config.password)
    // Keep the exact href returned by the server. Some NAS WebDAV servers use a
    // non-standard encoding for Unicode folder names, so rebuilding it loses the resource.
    private val resourceUrls = mutableMapOf<String, okhttp3.HttpUrl>()

    private val propfindBody = """
        <?xml version="1.0" encoding="utf-8"?>
        <D:propfind xmlns:D="DAV:">
            <D:prop>
                <D:getcontentlength/>
                <D:getlastmodified/>
                <D:resourcetype/>
            </D:prop>
        </D:propfind>
    """.trimIndent().toRequestBody("application/xml".toMediaType())

    fun rootFolders(): List<String> {
        val request = Request.Builder().url(base).header("Authorization", auth).header("Depth", "1")
            .method("PROPFIND", propfindBody).build()
        val entries = http.newCall(request).execute().use { response ->
            check(response.code / 100 == 2) { "WebDAV ${response.code}: ${response.message}" }
            parseMultiStatus(response.body?.charStream() ?: error("WebDAV trả về dữ liệu rỗng"))
        }
        val baseUrl = base.toHttpUrl()
        val basePath = baseUrl.encodedPath.trimEnd('/')
        return entries.asSequence().filter { it.isCollection }.mapNotNull { entry ->
            val url = webDavResource(baseUrl, baseUrl, entry.href)
            Uri.decode(url.encodedPath.removePrefix(basePath).trim('/')).takeIf { it.isNotBlank() }
        }.distinct().sorted().toList()
    }

    override fun list(): List<RemoteEntry> {
        val found = mutableListOf<RemoteEntry>()
        val visited = mutableSetOf<String>()
        val baseUrl = base.toHttpUrl()
        val basePath = baseUrl.encodedPath.trimEnd('/')
        fun visit(requestUrl: okhttp3.HttpUrl, relative: String, depth: Int) {
            check(depth <= MAX_REMOTE_DEPTH) { "Cây thư mục WebDAV sâu quá giới hạn" }
            val visitKey = requestUrl.newBuilder().fragment(null).build().toString()
            if (!visited.add(visitKey)) return
            check(found.size <= MAX_REMOTE_ENTRIES) { "Nguồn WebDAV có quá nhiều mục" }
            val url = collectionUrl(requestUrl)
            val request = Request.Builder().url(url).header("Authorization", auth).header("Depth", "1")
                .method("PROPFIND", propfindBody).build()
            // Parsed while the body streams in, and the connection is released before descending.
            val responses = http.newCall(request).execute().use { response ->
                check(response.code / 100 == 2) { "WebDAV ${response.code}: ${response.message} tại $url" }
                parseMultiStatus(response.body?.charStream() ?: error("WebDAV trả về dữ liệu rỗng"))
            }
            check(responses.isNotEmpty()) { "WebDAV không trả về danh sách multistatus hợp lệ" }
            responses.forEach { entry ->
                // WebDAV servers commonly return either an absolute URL or a relative href.
                val hrefUrl = webDavResource(baseUrl, url, entry.href)
                val hrefPath = hrefUrl.encodedPath
                if (hrefPath != basePath && !hrefPath.startsWith("$basePath/")) return@forEach
                val path = Uri.decode(hrefPath.removePrefix(basePath).trim('/'))
                if (path.isBlank() || path.trimEnd('/') == relative.trim('/')) return@forEach
                val modified = entry.modified?.let(::parseHttpDate) ?: 0L
                val clean = path.trimEnd('/')
                found += RemoteEntry(clean, entry.size, entry.isCollection, modified)
                resourceUrls[clean] = hrefUrl
                if (entry.isCollection) visit(hrefUrl, clean, depth + 1)
            }
        }
        visit(baseUrl, "", 0)
        return found.distinctBy { it.path }
    }

    private fun parseHttpDate(value: String): Long = runCatching {
        java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).parse(value)?.time ?: 0L
    }.getOrDefault(0L)

    override fun range(path: String, offset: Long, length: Int): ByteArray {
        val url = resourceUrls[path.trim('/')] ?: (base + encodePath(path)).toHttpUrl()
        val request = Request.Builder().url(url).header("Authorization", auth)
            .header("Range", "bytes=$offset-${offset + length - 1}").build()
        return http.newCall(request).execute().use { response ->
            check(response.code == 206 || (offset == 0L && response.code == 200)) { "Server does not support metadata ranges: HTTP ${response.code}" }
            if (response.code == 206) check(response.header("Content-Range").orEmpty().startsWith("bytes $offset-")) { "Invalid range response" }
            val input = response.body?.byteStream() ?: error("Empty range response")
            input.use { it.readNBytesBounded(length) }
        }
    }

    override fun open(path: String): InputStream {
        val url = resourceUrls[path.trim('/')] ?: (base + encodePath(path)).toHttpUrl()
        val response = downloadHttp.newCall(Request.Builder().url(url).header("Authorization", auth).build()).execute()
        check(response.isSuccessful) { response.close(); "WebDAV download failed: ${response.code}" }
        return response.body?.byteStream() ?: run { response.close(); error("WebDAV returned an empty file") }
    }

    private fun collectionUrl(url: okhttp3.HttpUrl): okhttp3.HttpUrl = if (url.encodedPath.endsWith('/')) url
        else url.newBuilder().encodedPath(url.encodedPath + "/").build()

    private companion object {
        const val MAX_REMOTE_DEPTH = 32
        const val MAX_REMOTE_ENTRIES = 100_000

        fun normalizeBase(server: String, path: String): String {
            val raw = server.trim().let { if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it" }
            val url = raw.toHttpUrl()
            val prefix = url.toString().trimEnd('/')
            return prefix + path.trim('/').takeIf { it.isNotBlank() }?.let { "/" + it.split('/').joinToString("/") { part -> Uri.encode(part) } }.orEmpty() + "/"
        }

        fun encodePath(path: String): String = path.trim('/').split('/').filter { it.isNotBlank() }
            .joinToString("/") { Uri.encode(it) }
    }
}

private class SmbRemoteClient(private val appContext: Context, private val config: RemoteSourceConfig) : RemoteClient {
    private val allowLegacy = hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig.allowLegacy(appContext)
    private val vietnamese = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.isVietnamese(appContext)
    private fun hint(error: Throwable) = hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig.legacyHint(error, allowLegacy, vietnamese)?.let { " $it" }.orEmpty()
    // The default jCIFS response timeout is only 30 seconds. A NAS reached through
    // Tailscale can take longer to enumerate a large share, particularly after idle.
    private val context: CIFSContext = BaseContext(PropertyConfiguration(Properties().apply {
        setProperty("jcifs.smb.client.connTimeout", "180000")
        setProperty("jcifs.smb.client.responseTimeout", "180000")
        setProperty("jcifs.smb.client.soTimeout", "180000")
        setProperty("jcifs.smb.client.sessionTimeout", "180000")
        setProperty("jcifs.smb.client.maxRequestRetries", "1")
        setProperty("jcifs.smb.client.dfs.disabled", "true")
        setProperty("jcifs.smb.client.tcpNoDelay", "true")
        hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig.securityProperties(allowLegacy).forEach { (key, value) -> setProperty(key, value) }
    }))
        .withCredentials(NtlmPasswordAuthenticator(config.domain, config.username, config.password))
    private val serverName = config.server.trim()
        .replace('\\', '/')
        .removePrefix("//")
        .removePrefix("smb://")
        .removePrefix("SMB://")
        .trim('/')
        .substringBefore('/')
    private val rootUrl = "smb://$serverName/" + listOf(config.share.trim('/'), config.path.trim('/'))
        .filter { it.isNotBlank() }.joinToString("/") { encode(it) }.let { if (it.isBlank()) "" else "$it/" }
    fun rootFolders(): List<String> = try {
        SmbFile(rootUrl, context).use { root ->
            root.listFiles().filter { it.isDirectory }.map { it.name.trimEnd('/') }.sorted()
        }
    } catch (e: jcifs.smb.SmbException) {
        throw IOException("Không đọc được thư mục gốc SMB '$rootUrl': ${e.message ?: "không có quyền hoặc Share không khả dụng"}.${hint(e)}")
    }
    override fun list(): List<RemoteEntry> {
        val result = mutableListOf<RemoteEntry>()
        try {
            fun visit(file: SmbFile, relative: String, depth: Int) {
                check(depth <= MAX_REMOTE_DEPTH) { "Cây thư mục SMB sâu quá giới hạn" }
                check(result.size <= MAX_REMOTE_ENTRIES) { "Nguồn SMB có quá nhiều mục" }
                val children = listFilesWithRetry(file)
                children.forEach { child ->
                    try {
                        val path = if (relative.isBlank()) child.name.trimEnd('/') else "$relative/${child.name.trimEnd('/')}"
                        val directory = child.isDirectory
                        result += RemoteEntry(path, if (directory) 0 else child.length(), directory, child.lastModified())
                        if (directory) visit(child, path, depth + 1)
                    } finally {
                        child.close()
                    }
                }
            }
            SmbFile(rootUrl, context).use { visit(it, "", 0) }
        } catch (e: jcifs.smb.SmbException) {
            throw IOException("SMB không mở được đường dẫn '$rootUrl': ${e.message ?: "không tìm thấy thư mục/share"}. Kiểm tra IP, Share name (ví dụ Music), quyền tài khoản và SMB server.${hint(e)}")
        }
        return result
    }
    override fun range(path: String, offset: Long, length: Int): ByteArray =
        SmbFile(rootUrl + path.split('/').joinToString("/") { encode(it) }, context).use { file ->
            file.openRandomAccess("r").use { input ->
                input.seek(offset)
                val buffer = ByteArray(length)
                var count = 0
                while (count < length) {
                    val read = input.read(buffer, count, length - count)
                    if (read < 0) break
                    if (read == 0) break
                    count += read
                }
                buffer.copyOf(count)
            }
        }

    override fun open(path: String): InputStream {
        val file = SmbFile(rootUrl + path.split('/').joinToString("/") { encode(it) }, context)
        val stream = try { file.inputStream } catch (error: Exception) { file.close(); throw error }
        // Closing the stream must also release the SmbFile's tree handle.
        return object : java.io.FilterInputStream(stream) {
            override fun close() { try { super.close() } finally { file.close() } }
        }
    }

    override fun close() {
        context.close()
    }

    private fun encode(value: String) = Uri.encode(value, "/")

    private fun listFilesWithRetry(file: SmbFile): Array<SmbFile> {
        var lastError: jcifs.smb.SmbException? = null
        repeat(3) { attempt ->
            try {
                return file.listFiles()
            } catch (error: jcifs.smb.SmbException) {
                lastError = error
                if (attempt < 2) Thread.sleep(400L * (attempt + 1))
            }
        }
        throw lastError ?: jcifs.smb.SmbException("Không thể đọc thư mục SMB")
    }

    private companion object {
        const val MAX_REMOTE_DEPTH = 32
        const val MAX_REMOTE_ENTRIES = 100_000
    }
}

private fun InputStream.readNBytesBounded(length: Int): ByteArray {
    val bytes = ByteArray(length)
    var count = 0
    while (count < length) {
        val read = read(bytes, count, length - count)
        // A stream that returns 0 is not making progress; stop instead of spinning.
        if (read <= 0) break
        count += read
    }
    return bytes.copyOf(count)
}

private fun android.media.MediaDataSource.borrowed(): android.media.MediaDataSource {
    val parent = this
    return object : android.media.MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int) = parent.readAt(position, buffer, offset, size)
        override fun getSize() = parent.size
        override fun close() = Unit
    }
}
