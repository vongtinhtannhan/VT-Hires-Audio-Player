package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SmartCacheWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write { runWork() }

    private suspend fun runWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return@withContext Result.success()
        hires.vppdangngoan.vthiresaudio.core.common.promoteToForeground(this@SmartCacheWorker, 2405, "Đang tải cache nhạc")
        val db = MusicDatabaseProvider.get(applicationContext)
        val groups = listOf(
            db.trackDao().getRecentlyAdded(5), db.trackDao().getRecentlyPlayed(5),
            db.trackDao().getMostPlayed(5), db.trackDao().getNewestFavorites(5),
        )
        val targets = groups.flatten().distinctBy { it.id }.filter { it.uri.startsWith("navidrome://") || it.uri.startsWith("smb://") || it.uri.startsWith("webdav://") }
        val directory = File(applicationContext.filesDir, DIRECTORY).also { it.mkdirs() }
        val maxBytes = prefs.getLong(KEY_MAX_BYTES, DEFAULT_MAX_BYTES).takeIf { it > 0 } ?: Long.MAX_VALUE
        val keep = linkedSetOf<String>()
        var remaining = maxBytes
        // Retain usable target files in priority order without exceeding the budget.
        targets.forEach { track ->
            val key = cacheName(track.uri)
            val file = File(directory, "$key.audio")
            if (file.exists() && file.length() > 0 && file.length() <= remaining) {
                keep += key
                remaining -= file.length()
            }
        }
        directory.listFiles()?.filter { it.extension == "audio" && it.nameWithoutExtension !in keep }?.forEach { file ->
            if (hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackCacheFiles.deleteIfUnused(file)) {
                File(file.path + ".original").delete()
                File(directory, file.nameWithoutExtension + ".uri").delete()
            } else {
                // An open renderer owns this entry until close; include its bytes
                // so a refresh cannot exceed the budget with replacement files.
                keep += file.nameWithoutExtension
                remaining = (remaining - file.length()).coerceAtLeast(0)
            }
        }
        var cached = 0
        var failed = 0
        targets.forEachIndexed { index, track ->
            TaskControl.awaitIfPaused(applicationContext, TaskControl.SMART_CACHE)
            setProgress(workDataOf(KEY_DONE to index, KEY_TOTAL to targets.size, KEY_TITLE to track.title, KEY_CACHED to cached, KEY_FAILED to failed))
            if (cacheName(track.uri) in keep) { cached++; return@forEachIndexed }
            if (remaining <= 0 || (track.fileSize ?: 0L) > remaining) return@forEachIndexed
            runCatching { cacheTrack(track, directory, remaining) }.onSuccess { file ->
                if (file != null) {
                    remaining -= file.length()
                    keep += cacheName(track.uri)
                    cached++
                }
            }.onFailure {
                if (it is CancellationException) throw it
                failed++
                hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(
                    applicationContext, "smart-cache",
                    "Không cache được '${track.title}' (${track.uri}): ${it.message ?: it.javaClass.simpleName}",
                )
            }
        }
        Result.success(workDataOf(KEY_DONE to targets.size, KEY_TOTAL to targets.size, KEY_CACHED to cached, KEY_FAILED to failed))
    }

    private suspend fun cacheTrack(track: TrackEntity, directory: File, maxBytes: Long): File? {
        val target = File(directory, cacheName(track.uri) + ".audio")
        if (target.exists() && target.length() > 0) return target
        when {
            track.uri.startsWith("navidrome://") -> {
                val saved = NavidromeCredentialStore(applicationContext).load()
                val manager = NavidromeDownloadManager(applicationContext)
                val trackId = track.uri.removePrefix("navidrome://")
                val offline = manager.cachedFile(trackId)
                if (offline != null) {
                    hires.vppdangngoan.vthiresaudio.source.navidrome.writeCacheFile(target, maxBytes) { offline.inputStream() }
                    if (NavidromeDownloadManager.hasOriginalRequest(offline)) File(target.path + ".original").writeText("raw-v1:${target.length()}")
                } else {
                    warmOriginalUnlessDataSaver(applicationContext) {
                        manager.downloadTo(saved.server, saved.username, saved.password, trackId, target, maxBytes)
                    } ?: return null
                }
            }
            else -> {
                val config = RemoteSourceStore(applicationContext).load(track.sourceId)
                    ?: throw java.io.IOException("Thiếu cấu hình nguồn SMB/WebDAV cho '${track.title}' (sourceId=${track.sourceId}). Mở Cài đặt → Nguồn xa để cấu hình lại.")
                RemoteMusicScanner(applicationContext, MusicDatabaseProvider.get(applicationContext)).download(config, track.uri, target, maxBytes)
            }
        }
        val metadata = File(directory, cacheName(track.uri) + ".uri")
        try {
            metadata.writeText(track.uri)
        } catch (error: Exception) {
            target.delete()
            metadata.delete()
            throw error
        }
        return target
    }

    companion object {
        const val UNIQUE_WORK = "smart-music-cache"
        const val PREFS = "smart_cache_preferences"
        const val KEY_ENABLED = "enabled"
        const val KEY_MAX_BYTES = "max_bytes"
        const val DEFAULT_MAX_BYTES = 512L * 1024L * 1024L
        const val DIRECTORY = "smart-cache"
        const val KEY_DONE = "done"; const val KEY_TOTAL = "total"; const val KEY_TITLE = "title"; const val KEY_CACHED = "cached"; const val KEY_FAILED = "failed"
        fun cacheName(uri: String): String = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}
