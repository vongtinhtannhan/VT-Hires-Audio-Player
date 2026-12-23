package hires.vppdangngoan.vthiresaudio.source.local

import android.net.Uri
import android.os.Bundle
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.ScanSeenEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.preservingUserData
import hires.vppdangngoan.vthiresaudio.core.database.matchesScanFingerprint
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import java.util.concurrent.atomic.AtomicLong

class LocalScanWorker(appContext: android.content.Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.scan { runWork() }

    private suspend fun runWork(): Result {
        val treeUri = inputData.getString(KEY_TREE_URI)?.let(Uri::parse) ?: return Result.failure()
        val sourceId = inputData.getLong(KEY_SOURCE_ID, -1L)
        if (sourceId < 0) return Result.failure()

        val database = MusicDatabaseProvider.get(applicationContext)
        val scanMode = applicationContext.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getString("scan_performance", "slow") ?: "slow"
        val lastProgressAt = AtomicLong(0L)
        val scanner = LocalMusicScanner(applicationContext)
        if (!LocalScanScheduler.hasReadPermission(applicationContext, treeUri)) {
            return Result.failure(androidx.work.workDataOf(
                KEY_PERMISSION_REQUIRED to true,
                KEY_ERROR to hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(applicationContext, "Quyền truy cập thư mục đã bị thu hồi", "Folder access was revoked")
            ))
        }
        hires.vppdangngoan.vthiresaudio.core.common.promoteToForeground(this, FOREGROUND_ID, hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(applicationContext, "Đang quét thư viện nhạc", "Scanning music library"))
        return runCatching {
            val generation = System.currentTimeMillis()
            database.trackDao().clearSeen(sourceId)
            // Two queries up front replace three per file: what the library already knows about
            // this source, and which of its cover files still exist on disk.
            val known = database.trackDao().scanSnapshot(sourceId).associateBy { it.uri }
            val healthyArtwork = database.artworkDao().filesForSource(sourceId).filter { it.isReadable() }.mapTo(HashSet()) { it.id }
            val skipSounds = applicationContext.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean(SKIP_SHORT_SOUNDS_KEY, true)
            // Ringtones and short files: new ones stay out, ones already in the library are hidden.
            val wanted = database.libraryExclusionDao().wantedUris(sourceId).toSet()
            val hiddenSounds = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
            val movedFolders = java.util.concurrent.ConcurrentLinkedQueue<hires.vppdangngoan.vthiresaudio.core.database.TrackFolder>()
            val pending = mutableListOf<TrackEntity>()
            // "Seen" markers are batched with the track rows instead of one write per file.
            val pendingSeen = mutableListOf<ScanSeenEntity>()
            val pendingLock = kotlinx.coroutines.sync.Mutex()
            suspend fun flushPending() {
                val (batch, seen) = pendingLock.withLock {
                    (pending.toList() to pendingSeen.toList()).also { pending.clear(); pendingSeen.clear() }
                }
                if (batch.isNotEmpty()) database.trackDao().upsertAll(batch, preserveUserData = true)
                if (seen.isNotEmpty()) database.trackDao().recordSeenBatch(seen)
            }
            suspend fun markSeen(uri: String, track: TrackEntity? = null) {
                val flush = pendingLock.withLock {
                    pendingSeen += ScanSeenEntity(sourceId, uri, generation)
                    if (track != null) pending += track
                    pending.size + pendingSeen.size >= 100
                }
                if (flush) flushPending()
            }
            val scanResult = scanner.scan(treeUri, sourceId, inputData.getStringArray(KEY_IGNORED_DIRS).orEmpty().toSet(),
                onTrack = { scannedTrack ->
                    // A new file has nothing to preserve, so only known tracks cost a lookup.
                    val old = if (scannedTrack.uri in known) database.trackDao().findBySourceUri(sourceId, scannedTrack.uri) else null
                    markSeen(scannedTrack.uri, scannedTrack.preservingUserData(old))
                },
                onArtwork = { _, bytes, mimeType -> database.artworkDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.save(applicationContext, bytes, mimeType)) },
                onLyrics = { uri, content -> database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = uri, content = content, updatedAt = System.currentTimeMillis())) },
                onArtist = { name -> database.libraryDao().upsertArtist(hires.vppdangngoan.vthiresaudio.core.database.ArtistEntity(name = name)) },
                onAlbum = { title, artistId, year -> database.libraryDao().upsertAlbum(hires.vppdangngoan.vthiresaudio.core.database.AlbumEntity(title = title, artistId = artistId, year = year)) },
                onCurrentFile = { name ->
                    val now = System.currentTimeMillis()
                    if (now - lastProgressAt.get() >= 350L) {
                        lastProgressAt.set(now)
                        setProgress(androidx.work.workDataOf(KEY_CURRENT_FILE to name, KEY_PAUSED to isPaused()))
                    }
                },
                isPaused = { isPaused() },
                shouldSkip = { uri, size, modifiedAt, sidecars ->
                    known[uri]?.let { track ->
                        // Reuse only healthy covers or confirmed absence for this
                        // exact file fingerprint; failed parsing is always retried.
                        val artworkReady = track.artworkId != null && track.artworkId in healthyArtwork
                        val unchanged = track.matchesScanFingerprint(size, modifiedAt, sidecars) &&
                            track.title.isNotBlank() &&
                            !hires.vppdangngoan.vthiresaudio.source.local.isDocumentPathTitle(track.title, android.net.Uri.decode(uri).substringAfterLast('/').substringAfterLast(':')) &&
                            (artworkReady || (track.artworkId == null && MissingArtworkCache.contains(applicationContext, uri, size, modifiedAt)))
                        if (unchanged) markSeen(uri)
                        unchanged
                    } == true
                },
                generation = generation,
                parallelism = if (scanMode == "turbo") 4 else 1,
                slowMode = scanMode != "turbo",
                onProgress = { scanned, imported ->
                    val now = System.currentTimeMillis()
                    if (now - lastProgressAt.get() >= 350L) {
                        lastProgressAt.set(now)
                        setProgress(androidx.work.workDataOf(KEY_SCANNED to scanned, KEY_IMPORTED to imported, KEY_PAUSED to isPaused()))
                    }
                },
                // An unreadable file is still present: keep its row, and retry it next scan.
                onFailed = { uri -> markSeen(uri) },
                onFolder = { uri, folder, folderPath ->
                    known[uri]?.takeIf { it.folderPath != folderPath }
                        ?.let { movedFolders += hires.vppdangngoan.vthiresaudio.core.database.TrackFolder(it.id, folder ?: it.folder, folderPath) }
                },
                skipSound = { uri ->
                    if (!skipSounds || uri in wanted) false
                    else {
                        if (uri in known) { hiddenSounds += uri; markSeen(uri) }
                        true
                    }
                })
            flushPending()
            if (movedFolders.isNotEmpty()) {
                movedFolders.chunked(500).forEach { database.trackDao().updateFolders(it) }
                database.libraryExclusionDao().refreshVisibility()
            }
            database.libraryExclusionDao().hideSkippedSounds(sourceId, hiddenSounds.toSet())
            if (scanResult.skipped > 0) DiagnosticLog.record(applicationContext, "local-scan", "${scanResult.skipped} ringtones, recordings or short files left out")
            if (scanResult.failed > 0) DiagnosticLog.record(applicationContext, "local-scan", "${scanResult.failed} files could not be read")
            if (hires.vppdangngoan.vthiresaudio.core.database.isSuspiciousEmptyScan(scanResult.scanned, database.musicSourceDao().countTracks(sourceId))) {
                return@runCatching Result.failure(androidx.work.workDataOf(KEY_ERROR to hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(applicationContext, "Nguồn không trả về bài hát nào; giữ nguyên thư viện hiện có. Xoá nguồn nếu đây là chủ ý.", "The source returned no songs; the existing library was kept. Remove the source if this is intended.")))
            }
            val relinked = database.trackDao().relinkMovedTracks(sourceId, generation, known.keys)
            if (relinked > 0) DiagnosticLog.record(applicationContext, "local-scan", "$relinked moved/renamed files kept their history and playlists")
            database.trackDao().deleteNotSeen(sourceId, generation)
            database.trackDao().clearSeen(sourceId)
            hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.afterWrites {
                database.musicSourceDao().cleanupOrphans()
                hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.prune(
                    applicationContext,
                    database.artworkDao().storedPaths(),
                )
            }
            Result.success(androidx.work.workDataOf(KEY_FAILED to scanResult.failed))
        }.getOrElse { error ->
            if (error is CancellationException) throw error
            DiagnosticLog.record(applicationContext, "local-scan", error)
            if (error is SecurityException) {
                return@getOrElse Result.failure(androidx.work.workDataOf(
                    KEY_PERMISSION_REQUIRED to true,
                    KEY_ERROR to hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(applicationContext, "Không còn quyền đọc thư mục đã chọn", "Read access to the selected folder is gone")
                ))
            }
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        }
    }

    private fun isPaused(): Boolean = applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).getBoolean("paused_${inputData.getLong(KEY_SOURCE_ID, -1L)}", false)

    companion object {
        const val KEY_TREE_URI = "tree_uri"
        const val KEY_SOURCE_ID = "source_id"
        const val KEY_IGNORED_DIRS = "ignored_dirs"
        const val KEY_SCANNED = "scanned"
        const val KEY_IMPORTED = "imported"
        const val KEY_CURRENT_FILE = "current_file"
        const val KEY_PAUSED = "paused"
        const val KEY_PERMISSION_REQUIRED = "permission_required"
        const val KEY_ERROR = "error"
        const val KEY_FAILED = "failed"
        private const val FOREGROUND_ID = 2403
        const val PREFS = "local_scan_control"
    }
}
