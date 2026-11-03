package hires.vppdangngoan.vthiresaudio.source.local

import android.content.Context
import android.net.Uri
import androidx.work.*
import hires.vppdangngoan.vthiresaudio.core.common.EmbeddedArtworkReader
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Repairs only cover links/cache; never rescans, replaces, or deletes songs. */
class ArtworkRepairWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write { runWork() }

    private suspend fun runWork(): Result = withContext(Dispatchers.IO) {
        val db = MusicDatabaseProvider.get(applicationContext)
        var afterId = 0L
        var repaired = 0
        var unavailable = 0
        var failed = 0
        while (true) {
            val page = db.trackDao().artworkRepairPage(afterId, 64)
            if (page.isEmpty()) break
            for (track in page) {
                currentCoroutineContext().ensureActive()
                afterId = track.id
                try {
                    val stored = track.artworkId?.let { db.artworkDao().findById(it) }
                    if (ArtworkFileStore.thumbnailBytes(stored)?.isNotEmpty() == true) continue
                    if (track.artworkId == null && MissingArtworkCache.contains(applicationContext, track.uri, track.fileSize ?: 0L, track.modifiedAt)) {
                        unavailable++; continue
                    }
                    val bytes = ArtworkFileStore.bytes(stored)
                        ?: EmbeddedArtworkReader.readChecked(applicationContext, Uri.parse(track.uri))
                    if (bytes == null) {
                        MissingArtworkCache.record(applicationContext, track.uri, track.fileSize ?: 0L, track.modifiedAt)
                        unavailable++; continue
                    }
                    MissingArtworkCache.remove(applicationContext, track.uri, track.fileSize ?: 0L, track.modifiedAt)
                    val art = ArtworkFileStore.save(applicationContext, bytes, null)
                    // Do not persist a non-decodable picture as a healthy cover.
                    if (ArtworkFileStore.thumbnailBytes(art)?.isNotEmpty() != true) { unavailable++; continue }
                    val id = db.artworkDao().upsert(art)
                    repaired += db.trackDao().repairArtworkLink(track.id, track.artworkId, id)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { failed++ }
            }
            setProgress(workDataOf("repaired" to repaired, "unavailable" to unavailable))
        }
        applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("repaired", repaired).putInt("unavailable", unavailable).putInt("failed", failed)
            .apply()
        // A file that stays unreadable must not restart this library-wide pass on every launch.
        if (failed > 0 && runAttemptCount < 2) return@withContext Result.retry()
        applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("version", VERSION).apply()
        Result.success(workDataOf("repaired" to repaired, "unavailable" to unavailable))
    }

    companion object {
        private const val PREFS = "artwork_repair"
        private const val VERSION = 1
        fun enqueueIfNeeded(context: Context) {
            if (context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("version", 0) >= VERSION) return
            WorkManager.getInstance(context).enqueueUniqueWork(
                "artwork-repair-$VERSION", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ArtworkRepairWorker>().build(),
            )
        }
    }
}
