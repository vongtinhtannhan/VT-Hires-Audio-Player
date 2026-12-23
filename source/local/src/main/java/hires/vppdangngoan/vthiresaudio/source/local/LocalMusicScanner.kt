package hires.vppdangngoan.vthiresaudio.source.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkEntity
import java.util.Locale
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay

data class ScanResult(val scanned: Int, val imported: Int, val skipped: Int, val failed: Int)

class LocalMusicScanner(
    private val context: Context,
    private val supportedExtensions: Set<String> = DEFAULT_EXTENSIONS,
) {
    suspend fun scan(
        treeUri: Uri,
        sourceId: Long,
        ignoredDirectoryNames: Set<String> = emptySet(),
        onTrack: suspend (TrackEntity) -> Unit,
        onArtwork: suspend (uri: String, bytes: ByteArray, mimeType: String?) -> Long? = { _, _, _ -> null },
        onLyrics: suspend (uri: String, content: String) -> Long? = { _, _ -> null },
        onArtist: suspend (name: String) -> Long? = { null },
        onAlbum: suspend (title: String, artistId: Long?, year: Int?) -> Long? = { _, _, _ -> null },
        onCurrentFile: suspend (name: String) -> Unit = { },
        isPaused: suspend () -> Boolean = { false },
        shouldSkip: suspend (uri: String, size: Long, modifiedAt: Long, sidecars: String?) -> Boolean = { _, _, _, _ -> false },
        generation: Long = System.currentTimeMillis(),
        parallelism: Int = 1,
        slowMode: Boolean = true,
        onProgress: suspend (scanned: Int, imported: Int) -> Unit = { _, _ -> },
        onFailed: suspend (uri: String) -> Unit = { },
        /** Folder of a file that [shouldSkip] left unread, so its stored folder can follow without a re-read. */
        onFolder: suspend (uri: String, folder: String?, folderPath: String) -> Unit = { _, _, _ -> },
        /** Asked only for MediaStore files that are ringtones, recordings or very short; true leaves the file out. */
        skipSound: suspend (uri: String) -> Boolean = { false },
    ): ScanResult {
        if (treeUri.scheme == MEDIASTORE_SCHEME) {
            return scanMediaStore(
                sourceId = sourceId,
                onTrack = onTrack,
                onArtwork = onArtwork,
                onLyrics = onLyrics,
                onArtist = onArtist,
                onAlbum = onAlbum,
                onCurrentFile = onCurrentFile,
                isPaused = isPaused,
                shouldSkip = shouldSkip,
                generation = generation,
                parallelism = parallelism,
                slowMode = slowMode,
                onProgress = onProgress,
                onFailed = onFailed,
                onFolder = onFolder,
                skipSound = skipSound,
            )
        }
        val rootNode = rootNode(treeUri) ?: return ScanResult(0, 0, 0, 1)
        var skipped = 0
        val failed = AtomicInteger(0)
        val files = mutableListOf<ScanNode>()
        val directoryEntries = mutableMapOf<String, List<ScanNode>>()
        val directoryFingerprints = mutableMapOf<String, String?>()
        // Listing runs on IO and costs one provider query per directory, not several per file.
        withContext(Dispatchers.IO) {
            fun visit(directory: ScanNode) {
                val children = listChildren(directory)
                directoryEntries[directory.key] = children
                val sidecars = children.filter { it.name?.lowercase(Locale.ROOT)?.let { name -> name.endsWith(".lrc") || name in folderCoverNames() } == true }
                directoryFingerprints[directory.key] = if (sidecars.any { it.lastModified <= 0 }) null else java.security.MessageDigest.getInstance("SHA-256").digest(sidecars.sortedBy { it.name }.joinToString("|") { "${it.name}:${it.size}:${it.lastModified}" }.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
                for (file in children) {
                    if (file.isDirectory) {
                        if (file.name in ignoredDirectoryNames) skipped++ else visit(file)
                    } else if (file.name.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT) in supportedExtensions) {
                        files += file
                    }
                }
            }
            visit(rootNode)
        }
        val scanned = AtomicInteger(0)
        val imported = AtomicInteger(0)
        // MediaMetadataRetriever/MediaExtractor are native components. Several
        // low-memory car head units crash when they are used concurrently, even
        // when Kotlin catches regular exceptions. Keep native metadata access
        // serialized; WorkManager still keeps the UI responsive.
        val semaphore = Semaphore(permits = parallelism.coerceIn(1, 4))
        withContext(Dispatchers.IO) {
            coroutineScope {
                // Process bounded batches. Creating one coroutine per file made large
                // car libraries exhaust the head unit memory and kill the app process.
                files.chunked(if (slowMode) 16 else 64).forEach { batch ->
                val readBefore = imported.get() + failed.get()
                batch.map { file -> async {
                semaphore.withPermit {
                    while (isPaused()) delay(400)
                    onCurrentFile(file.name ?: file.uri.lastPathSegment.orEmpty())
                    val fingerprint = directoryFingerprints[file.parentKey]
                    if (shouldSkip(file.uri.toString(), file.size, file.lastModified, fingerprint)) {
                        onFolder(file.uri.toString(), file.parentName, file.folderPath)
                        val current = scanned.incrementAndGet()
                        if (current % 8 == 0 || current == files.size) onProgress(current, imported.get())
                        return@withPermit
                    }
                        runCatching { readTrack(file, sourceId, directoryEntries[file.parentKey].orEmpty(), generation, onArtwork, onLyrics, onArtist, onAlbum) }
                            .onSuccess { track -> onTrack(track.copy(sidecarFingerprint = fingerprint)); imported.incrementAndGet() }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed.incrementAndGet(); onFailed(file.uri.toString()) }
                        val current = scanned.incrementAndGet()
                        if (current % 8 == 0 || current == files.size) onProgress(current, imported.get())
                    }
                } }.awaitAll()
                // Slow mode rests between batches that actually read files; an unchanged
                // library is skipped without sleeping.
                if (slowMode && imported.get() + failed.get() != readBefore) delay(SLOW_MODE_BATCH_PAUSE_MS)
                }
            }
        }
        return ScanResult(scanned.get(), imported.get(), skipped, failed.get())
    }

    /** One file or directory as reported by the provider, with the facts the scan needs. */
    internal class ScanNode(
        val uri: Uri,
        val name: String?,
        val isDirectory: Boolean,
        val size: Long,
        val lastModified: Long,
        /** [key] of the containing directory, and its name (the track's folder). */
        val parentKey: String?,
        val parentName: String?,
        /** Path of the containing directory below the scanned root. */
        val parentPath: String,
    ) {
        val key: String get() = uri.toString()
        /** Path of this node below the scanned root; the root itself is empty. */
        val path: String get() = if (parentKey == null) "" else "$parentPath/${name.orEmpty()}"
        val folderPath: String get() = hires.vppdangngoan.vthiresaudio.core.database.folderPathFromUri(key)
            ?: hires.vppdangngoan.vthiresaudio.core.database.folderPathOf(parentPath)
    }

    private fun rootNode(treeUri: Uri): ScanNode? {
        if (treeUri.scheme == "file") {
            val path = treeUri.path ?: return null
            val dir = java.io.File(path)
            return ScanNode(Uri.fromFile(dir), dir.name, true, 0L, 0L, null, null, "")
        }
        val root = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        check(root.exists() && root.isDirectory && root.canRead()) { "Cannot read scan directory: ${root.uri}" }
        return ScanNode(root.uri, root.name, true, 0L, 0L, null, null, "")
    }

    /** All children in a single ContentResolver query (or one File listing), never per-file lookups. */
    private fun listChildren(directory: ScanNode): List<ScanNode> {
        if (directory.uri.scheme == "file") {
            val dir = java.io.File(requireNotNull(directory.uri.path))
            check(dir.isDirectory && dir.canRead()) { "Cannot read scan directory: ${dir.path}" }
            val children = dir.listFiles() ?: error("Directory listing unavailable: ${dir.path}")
            return children.map { ScanNode(Uri.fromFile(it), it.name, it.isDirectory, it.length(), it.lastModified(), directory.key, directory.name, directory.path) }
        }
        val childrenUri = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(
            directory.uri, android.provider.DocumentsContract.getDocumentId(directory.uri))
        val projection = arrayOf(
            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
            android.provider.DocumentsContract.Document.COLUMN_SIZE,
            android.provider.DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val result = ArrayList<ScanNode>()
        val cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: error("Directory listing unavailable: ${directory.uri}")
        cursor.use {
            while (it.moveToNext()) {
                val id = it.getString(0) ?: continue
                val mime = if (it.isNull(2)) "" else it.getString(2)
                val isDirectory = mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR
                // Same rule as DocumentFile.isFile: a document without a type is not a file.
                if (!isDirectory && mime.isEmpty()) continue
                result += ScanNode(
                    uri = android.provider.DocumentsContract.buildDocumentUriUsingTree(directory.uri, id),
                    name = if (it.isNull(1)) null else it.getString(1),
                    isDirectory = isDirectory,
                    size = if (it.isNull(3)) 0L else it.getLong(3),
                    lastModified = if (it.isNull(4)) 0L else it.getLong(4),
                    parentKey = directory.key,
                    parentName = directory.name,
                    parentPath = directory.path,
                )
            }
        }
        return result
    }

    private data class MediaStoreCandidate(
        val uri: Uri,
        val name: String,
        val size: Long,
        val modifiedAt: Long,
        val folder: String?,
        val folderPath: String?,
        val albumId: Long?,
        /** A ringtone, notification, alarm, podcast or recording, or shorter than [MIN_MUSIC_MS]. */
        val notMusic: Boolean,
    )

    /** Scan shared internal storage and mounted USB through Android's supported API. */
    private suspend fun scanMediaStore(
        sourceId: Long,
        onTrack: suspend (TrackEntity) -> Unit,
        onArtwork: suspend (uri: String, bytes: ByteArray, mimeType: String?) -> Long?,
        onLyrics: suspend (uri: String, content: String) -> Long?,
        onArtist: suspend (name: String) -> Long?,
        onAlbum: suspend (title: String, artistId: Long?, year: Int?) -> Long?,
        onCurrentFile: suspend (name: String) -> Unit,
        isPaused: suspend () -> Boolean,
        shouldSkip: suspend (uri: String, size: Long, modifiedAt: Long, sidecars: String?) -> Boolean,
        generation: Long,
        parallelism: Int,
        slowMode: Boolean,
        onProgress: suspend (scanned: Int, imported: Int) -> Unit,
        onFailed: suspend (uri: String) -> Unit,
        onFolder: suspend (uri: String, folder: String?, folderPath: String) -> Unit,
        skipSound: suspend (uri: String) -> Boolean,
    ): ScanResult = withContext(Dispatchers.IO) {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.DISPLAY_NAME)
            add(MediaStore.Audio.Media.SIZE)
            add(MediaStore.Audio.Media.DATE_MODIFIED)
            add(MediaStore.Audio.Media.ALBUM_ID)
            if (Build.VERSION.SDK_INT >= 29) { add(MediaStore.Audio.Media.RELATIVE_PATH); add(MediaStore.Audio.Media.VOLUME_NAME) }
            else add(MediaStore.Audio.Media.DATA)
            add(MediaStore.Audio.Media.DURATION)
            addAll(notMusicColumns())
        }.toTypedArray()
        val candidates = mutableListOf<MediaStoreCandidate>()
        val mediaCursor = context.contentResolver.query(collection, projection, null, null, "${MediaStore.Audio.Media.DISPLAY_NAME} COLLATE NOCASE")
            ?: error("MediaStore listing unavailable")
        mediaCursor.use { cursor ->
            val idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val sizeColumn = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
            val modifiedColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_MODIFIED)
            val albumColumn = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
            val folderColumn = if (Build.VERSION.SDK_INT >= 29) cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH) else cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
            val volumeColumn = if (Build.VERSION.SDK_INT >= 29) cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME) else -1
            val durationColumn = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
            val flagColumns = notMusicColumns().map(cursor::getColumnIndex).filter { it >= 0 }
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameColumn).orEmpty()
                if (name.substringAfterLast('.', "").lowercase(Locale.ROOT) !in supportedExtensions) continue
                val id = cursor.getLong(idColumn)
                val rawFolder = folderColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getString)
                val folder = if (Build.VERSION.SDK_INT >= 29) rawFolder?.trimEnd('/')?.substringAfterLast('/')
                    else rawFolder?.substringBeforeLast('/')?.substringAfterLast('/')
                candidates += MediaStoreCandidate(
                    uri = android.content.ContentUris.withAppendedId(collection, id),
                    name = name,
                    size = sizeColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong) ?: 0L,
                    modifiedAt = (modifiedColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong) ?: 0L) * 1000L,
                    folder = folder,
                    folderPath = rawFolder?.let {
                        if (Build.VERSION.SDK_INT >= 29) mediaStoreFolderPath(volumeColumn.takeIf { column -> column >= 0 }?.let(cursor::getString), it)
                        else hires.vppdangngoan.vthiresaudio.core.database.folderPathOf(it.substringBeforeLast('/'))
                    },
                    albumId = albumColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong),
                    notMusic = isNotMusic(flagColumns.any { cursor.getInt(it) != 0 },
                        durationColumn.takeIf { it >= 0 && !cursor.isNull(it) }?.let(cursor::getLong)),
                )
            }
        }
        val scanned = AtomicInteger(0)
        val imported = AtomicInteger(0)
        val failed = AtomicInteger(0)
        val skippedSounds = AtomicInteger(0)
        val semaphore = Semaphore(permits = parallelism.coerceIn(1, 4))
        coroutineScope {
            candidates.chunked(if (slowMode) 16 else 64).forEach { batch ->
                val readBefore = imported.get() + failed.get()
                batch.map { candidate -> async {
                    semaphore.withPermit {
                        while (isPaused()) delay(400)
                        onCurrentFile(candidate.name)
                        if (candidate.notMusic && skipSound(candidate.uri.toString())) {
                            skippedSounds.incrementAndGet()
                        } else if (shouldSkip(candidate.uri.toString(), candidate.size, candidate.modifiedAt, "mediastore")) {
                            candidate.folderPath?.let { onFolder(candidate.uri.toString(), candidate.folder, it) }
                        } else {
                            runCatching {
                                readMediaStoreTrack(candidate, sourceId, generation, onArtwork, onLyrics, onArtist, onAlbum)
                            }.onSuccess {
                                onTrack(it)
                                imported.incrementAndGet()
                            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; failed.incrementAndGet(); onFailed(candidate.uri.toString()) }
                        }
                        val current = scanned.incrementAndGet()
                        if (current % 8 == 0 || current == candidates.size) onProgress(current, imported.get())
                    }
                } }.awaitAll()
                if (slowMode && imported.get() + failed.get() != readBefore) delay(SLOW_MODE_BATCH_PAUSE_MS)
            }
        }
        ScanResult(scanned.get(), imported.get(), skippedSounds.get(), failed.get())
    }

    private suspend fun readMediaStoreTrack(
        candidate: MediaStoreCandidate,
        sourceId: Long,
        generation: Long,
        onArtwork: suspend (String, ByteArray, String?) -> Long?,
        onLyrics: suspend (String, String) -> Long?,
        onArtist: suspend (String) -> Long?,
        onAlbum: suspend (String, Long?, Int?) -> Long?,
    ): TrackEntity {
        val retriever = MediaMetadataRetriever()
        return try {
            val tags = hires.vppdangngoan.vthiresaudio.core.common.Id3TextReader.read(context, candidate.uri)
            fun metadata(key: Int) = tags[key] ?: retriever.metadata(key)
            retriever.setDataSource(context, candidate.uri)
            val audioFormat = readAudioFormat(candidate.uri)
            // Large embedded images can exhaust the heap on 2 GB automotive units.
            // Album art is optional, so skip pathological payloads instead of losing
            // the whole scan/playback process.
            // Keep large embedded art; ArtworkFileStore downsamples and compresses it.
            var artworkReadComplete = true
            val cover = try {
                hires.vppdangngoan.vthiresaudio.core.common.EmbeddedArtworkReader.readChecked(context, candidate.uri, retriever.embeddedPicture)
                    ?: candidate.albumId?.let(::readMediaStoreAlbumArt)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                artworkReadComplete = false
                null
            }
            val stored = cover?.let { storeCover(candidate.uri.toString(), it, onArtwork) }
            if (stored?.failed == true) artworkReadComplete = false
            val artworkId = stored?.id
            val artistName = metadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val albumArtist = metadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: artistName
            val artistId = artistName?.let { onArtist(it) }
            val year = metadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()
            val albumOwnerId = albumArtist?.let { onArtist(it) }
            val albumId = metadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { onAlbum(it, albumOwnerId, year) }
            TrackEntity(
                sourceId = sourceId,
                uri = candidate.uri.toString(),
                title = metadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: candidate.name.substringBeforeLast('.'),
                albumId = albumId,
                artistId = artistId, artistName = artistName,
                albumArtist = albumArtist,
                genre = metadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = year,
                trackNumber = metadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                discNumber = metadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                durationMs = metadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                codec = hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel(candidate.name.substringAfterLast('.', "audio"), audioFormat?.getStringOrNull(MediaFormat.KEY_MIME)),
                bitrate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_BIT_RATE)?.div(1000)
                    ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000),
                sampleRate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE),
                bitDepth = audioFormat?.getIntegerOrNull("bits-per-sample")
                    ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
                    ?: audioFormat?.getIntegerOrNull(MediaFormat.KEY_PCM_ENCODING)?.let { encoding -> when (encoding) { 2 -> 16; 3 -> 8; 4 -> 32; else -> null } },
                channels = audioFormat?.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT),
                fileSize = candidate.size,
                artworkId = artworkId,
                lyricsId = null,
                sidecarFingerprint = "mediastore",
                dateAdded = System.currentTimeMillis(),
                modifiedAt = candidate.modifiedAt,
                scanGeneration = generation,
                metadataVersion = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION,
                folder = candidate.folder,
                folderPath = candidate.folderPath,
                qualityCategory = computeQualityCategory(
                    codec = hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel(candidate.name.substringAfterLast('.', "audio"), audioFormat?.getStringOrNull(MediaFormat.KEY_MIME)),
                    bitDepth = audioFormat?.getIntegerOrNull("bits-per-sample") ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
                        ?: audioFormat?.getIntegerOrNull(MediaFormat.KEY_PCM_ENCODING)?.let { encoding -> when (encoding) { 2 -> 16; 3 -> 8; 4 -> 32; else -> null } },
                    sampleRate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE),
                    bitrate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_BIT_RATE)?.div(1000) ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)
                )
            ).also {
                if (artworkReadComplete && (cover == null || stored?.rejected == true)) MissingArtworkCache.record(context, candidate.uri.toString(), candidate.size, candidate.modifiedAt)
                else MissingArtworkCache.remove(context, candidate.uri.toString(), candidate.size, candidate.modifiedAt)
            }
        } finally {
            retriever.release()
        }
    }

    private fun readMediaStoreAlbumArt(albumId: Long): ByteArray? {
        val uri = Uri.parse("content://media/external/audio/albumart/$albumId")
        return context.contentResolver.openInputStream(uri)?.use { it.readBoundedBytes(MAX_ARTWORK_BYTES) }
    }

    private class StoredCover(val id: Long?, val rejected: Boolean = false, val failed: Boolean = false)

    /**
     * Album art is optional: a cover that cannot be decoded (or saved) must never keep the track
     * itself out of the library. An undecodable image counts as "no cover" for this file version.
     */
    private suspend fun storeCover(uri: String, cover: ByteArray, onArtwork: suspend (String, ByteArray, String?) -> Long?): StoredCover = try {
        StoredCover(onArtwork(uri, cover, hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.mimeTypeOf(cover)))
    } catch (error: kotlinx.coroutines.CancellationException) {
        throw error
    } catch (error: IllegalArgumentException) {
        hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(context, "local-scan-artwork", "unreadable cover skipped: ${error.message}")
        StoredCover(null, rejected = true)
    } catch (error: Exception) {
        hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(context, "local-scan-artwork", error)
        StoredCover(null, failed = true)
    }

    private suspend fun readTrack(file: ScanNode, sourceId: Long, siblings: List<ScanNode>, generation: Long, onArtwork: suspend (String, ByteArray, String?) -> Long?, onLyrics: suspend (String, String) -> Long?, onArtist: suspend (String) -> Long?, onAlbum: suspend (String, Long?, Int?) -> Long?): TrackEntity {
        val uri = file.uri
        val fileSize = file.size
        val modifiedAt = file.lastModified
        val retriever = MediaMetadataRetriever()
        return try {
            val tags = hires.vppdangngoan.vthiresaudio.core.common.Id3TextReader.read(context, uri)
            fun metadata(key: Int) = tags[key] ?: retriever.metadata(key)
            retriever.setDataSource(context, uri)
            val audioFormat = readAudioFormat(uri)
            // Keep large embedded art; ArtworkFileStore downsamples and compresses it.
            var artworkReadComplete = true
            val cover = try {
                hires.vppdangngoan.vthiresaudio.core.common.EmbeddedArtworkReader.readChecked(context, uri, retriever.embeddedPicture)
                    ?: findFolderCover(siblings)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                artworkReadComplete = false
                null
            }
            val stored = cover?.let { storeCover(uri.toString(), it, onArtwork) }
            if (stored?.failed == true) artworkReadComplete = false
            val artworkId = stored?.id
            // Read a sidecar LRC file with the same base name when available.
            val lyricsId = findSidecarLyrics(file, siblings)?.let { onLyrics(uri.toString(), it) }
            val artistName = metadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
            val albumArtist = metadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: artistName
            val artistId = artistName?.let { onArtist(it) }
            val year = metadata(MediaMetadataRetriever.METADATA_KEY_YEAR)?.toIntOrNull()
            val albumOwnerId = albumArtist?.let { onArtist(it) }
            val albumId = metadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.let { onAlbum(it, albumOwnerId, year) }
            TrackEntity(
                sourceId = sourceId,
                uri = uri.toString(),
                title = scannedTitle(metadata(MediaMetadataRetriever.METADATA_KEY_TITLE), file.name),
                albumId = albumId,
                artistId = artistId, artistName = artistName,
                albumArtist = albumArtist,
                genre = metadata(MediaMetadataRetriever.METADATA_KEY_GENRE),
                year = year,
                trackNumber = metadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                discNumber = metadata(MediaMetadataRetriever.METADATA_KEY_DISC_NUMBER)?.substringBefore('/')?.toIntOrNull(),
                durationMs = metadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                codec = hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel(uri.lastPathSegment.orEmpty().substringAfterLast('.', "audio"), audioFormat?.getStringOrNull(MediaFormat.KEY_MIME)),
                bitrate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_BIT_RATE)?.div(1000)
                    ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000),
                sampleRate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE),
                bitDepth = audioFormat?.getIntegerOrNull("bits-per-sample")
                    ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
                    ?: audioFormat?.getIntegerOrNull(MediaFormat.KEY_PCM_ENCODING)?.let { encoding -> when (encoding) { 2 -> 16; 3 -> 8; 4 -> 32; else -> null } },
                channels = audioFormat?.getIntegerOrNull(MediaFormat.KEY_CHANNEL_COUNT),
                fileSize = fileSize,
                artworkId = artworkId,
                lyricsId = lyricsId,
                dateAdded = System.currentTimeMillis(),
                modifiedAt = modifiedAt,
                scanGeneration = generation,
                metadataVersion = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.VERSION,
                folder = file.parentName,
                folderPath = file.folderPath,
                qualityCategory = computeQualityCategory(
                    codec = hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel(uri.lastPathSegment.orEmpty().substringAfterLast('.', "audio"), audioFormat?.getStringOrNull(MediaFormat.KEY_MIME)),
                    bitDepth = audioFormat?.getIntegerOrNull("bits-per-sample")
                        ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull()
                        ?: audioFormat?.getIntegerOrNull(MediaFormat.KEY_PCM_ENCODING)?.let { encoding -> when (encoding) { 2 -> 16; 3 -> 8; 4 -> 32; else -> null } },
                    sampleRate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_SAMPLE_RATE),
                    bitrate = audioFormat?.getIntegerOrNull(MediaFormat.KEY_BIT_RATE)?.div(1000)
                        ?: metadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.div(1000)
                )
            ).also {
                if (artworkReadComplete && (cover == null || stored?.rejected == true)) MissingArtworkCache.record(context, uri.toString(), fileSize, modifiedAt)
                else MissingArtworkCache.remove(context, uri.toString(), fileSize, modifiedAt)
            }
        } finally {
            retriever.release()
        }
    }

    private fun readAudioFormat(uri: Uri): MediaFormat? = runCatching {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            (0 until extractor.trackCount).asSequence().map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getStringOrNull(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
        } finally {
            extractor.release()
        }
    }.getOrNull()

    private fun findFolderCover(siblings: List<ScanNode>): ByteArray? {
        val names = folderCoverNames()
        return siblings.firstOrNull { !it.isDirectory && it.name?.lowercase(Locale.ROOT) in names }?.let { context.contentResolver.openInputStream(it.uri)?.use { stream -> stream.readBoundedBytes(MAX_ARTWORK_BYTES) } }
    }

    private fun folderCoverNames(): Set<String> = FOLDER_COVER_NAMES

    private val FOLDER_COVER_NAMES = setOf(
        "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
        "folder.jpg", "folder.jpeg", "folder.png", "folder.webp",
        "front.jpg", "front.jpeg", "front.png", "front.webp",
        "albumart.jpg", "albumart.jpeg", "albumart.png", "albumart.webp",
        "albumartsmall.jpg", "albumartlarge.jpg", "artwork.jpg", "artwork.jpeg",
        "artwork.png", "artwork.webp", "thumbnail.jpg", "thumbnail.png",
        "poster.jpg", "poster.png",
    )

    private suspend fun findSidecarLyrics(file: ScanNode, siblings: List<ScanNode>): String? {
        val baseName = file.name.orEmpty().substringBeforeLast('.', file.name.orEmpty())
        val lyricFile = siblings.firstOrNull {
            !it.isDirectory && it.name?.substringBeforeLast('.', "")?.equals(baseName, ignoreCase = true) == true && it.name?.substringAfterLast('.', "")?.equals("lrc", ignoreCase = true) == true
        } ?: return null
        return try {
            context.contentResolver.openInputStream(lyricFile.uri)?.let { hires.vppdangngoan.vthiresaudio.core.common.BoundedLyricsReader.read(it) }
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (error: Exception) {
            hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(context, "local-lyrics", error)
            null
        }
    }

    private fun java.io.InputStream.readBoundedBytes(maxBytes: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (total < maxBytes) {
            val count = read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (count <= 0) break
            output.write(buffer, 0, count)
            total += count
        }
        return output.toByteArray()
    }

    private fun MediaMetadataRetriever.metadata(key: Int): String? = extractMetadata(key)?.takeIf { it.isNotBlank() }

    private fun MediaFormat.getIntegerOrNull(key: String): Int? = if (containsKey(key)) getInteger(key) else null
    private fun MediaFormat.getStringOrNull(key: String): String? = if (containsKey(key)) getString(key) else null

    companion object {
        private const val MEDIASTORE_SCHEME = "mediastore"
        private const val MAX_ARTWORK_BYTES = 32 * 1024 * 1024
        private const val MAX_LYRICS_CHARS = 1_000_000
        private const val SLOW_MODE_BATCH_PAUSE_MS = 25L
        val DEFAULT_EXTENSIONS = hires.vppdangngoan.vthiresaudio.core.model.PLAYABLE_AUDIO_EXTENSIONS
        
        fun computeQualityCategory(codec: String?, bitDepth: Int?, sampleRate: Int?, bitrate: Int?): String {
            return hires.vppdangngoan.vthiresaudio.core.model.audioQuality(codec, bitDepth, sampleRate)
        }
    }
}
