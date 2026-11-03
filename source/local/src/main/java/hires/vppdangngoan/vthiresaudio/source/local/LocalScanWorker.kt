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
                KEY_ERROR to "Quyền truy cập thư mục đã bị thu hồi"
            ))
        }
        hires.vppdangngoan.vthiresaudio.core.common.promoteToForeground(this, FOREGROUND_ID, "Đang quét thư viện nhạc")
        return runCatching {
            val generation = System.currentTimeMillis()
            database.trackDao().clearSeen(sourceId)
            val pending = mutableListOf<TrackEntity>()
            val pendingLock = kotlinx.coroutines.sync.Mutex()
            suspend fun flushPending() {
                val batch = pendingLock.withLock { pending.toList().also { pending.clear() } }
                if (batch.isNotEmpty()) database.trackDao().upsertAll(batch)
            }
            val scanResult = scanner.scan(treeUri, sourceId, inputData.getStringArray(KEY_IGNORED_DIRS).orEmpty().toSet(),
                onTrack = { scannedTrack ->
                    database.trackDao().recordSeen(ScanSeenEntity(sourceId, scannedTrack.uri, generation))
                    val old = database.trackDao().findBySourceUri(sourceId, scannedTrack.uri)
                    val preserved = scannedTrack.preservingUserData(old)
                    val flush = pendingLock.withLock { pending += preserved; pending.size >= 100 }
                    if (flush) flushPending()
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
                    database.trackDao().findBySourceUri(sourceId, uri)?.let { track ->
                        // Reuse only healthy covers or confirmed absence for this
                        // exact file fingerprint; failed parsing is always retried.
                        val artworkReady = track.artworkId?.let { artworkId ->
                            database.artworkDao().findById(artworkId)?.let { artwork ->
                                hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.displayModel(artwork) != null
                            }
                        } ?: false
                        val unchanged = track.matchesScanFingerprint(size, modifiedAt, sidecars) &&
                            track.title.isNotBlank() &&
                            (artworkReady || (track.artworkId == null && MissingArtworkCache.contains(applicationContext, uri, size, modifiedAt)))
                        if (unchanged) database.trackDao().recordSeen(ScanSeenEntity(sourceId, uri, generation))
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
                onFailed = { uri -> database.trackDao().recordSeen(ScanSeenEntity(sourceId, uri, generation)) })
            flushPending()
            if (scanResult.failed > 0) DiagnosticLog.record(applicationContext, "local-scan", "${scanResult.failed} files could not be read")
            if (hires.vppdangngoan.vthiresaudio.core.database.isSuspiciousEmptyScan(scanResult.scanned, database.musicSourceDao().countTracks(sourceId))) {
                return@runCatching Result.failure(androidx.work.workDataOf(KEY_ERROR to "Nguồn không trả về bài hát nào; giữ nguyên thư viện hiện có. Xoá nguồn nếu đây là chủ ý."))
            }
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
                    KEY_ERROR to "Không còn quyền đọc thư mục đã chọn"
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
