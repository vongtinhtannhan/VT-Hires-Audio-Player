package hires.vppdangngoan.vthiresaudio.source.navidrome

import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class NavidromeDownloadWorker(context: android.content.Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write { runWork() }

    private suspend fun runWork(): Result {
        val trackId = inputData.getString(KEY_TRACK_ID) ?: return Result.failure()
        if (NavidromeIdentity.parse(trackId) == null) return Result.failure() // Legacy IDs have no trustworthy account.
        val title = inputData.getString(KEY_TITLE) ?: trackId
        val artist = inputData.getString(KEY_ARTIST)
        val album = inputData.getString(KEY_ALBUM)
        val saved = NavidromeCredentialVault.load(applicationContext)
        if (saved.server.isBlank() || saved.username.isBlank() || saved.password.isBlank()) return Result.failure()
        return runCatching { NavidromeDownloadManager(applicationContext).download(saved.server, saved.username, saved.password, trackId, title, artist, album); Result.success() }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it; if (runAttemptCount < MAX_NETWORK_RETRIES && isTemporaryNetworkError(it)) Result.retry() else Result.failure() }
    }
    companion object { const val KEY_TRACK_ID = "track_id"; const val KEY_TITLE = "title"; const val KEY_ARTIST = "artist"; const val KEY_ALBUM = "album" }
}

fun enqueueNavidromeDownload(context: android.content.Context, trackId: String, title: String = trackId, artist: String? = null, album: String? = null) {
    val request = androidx.work.OneTimeWorkRequestBuilder<NavidromeDownloadWorker>()
        .setInputData(androidx.work.workDataOf(NavidromeDownloadWorker.KEY_TRACK_ID to trackId, NavidromeDownloadWorker.KEY_TITLE to title, NavidromeDownloadWorker.KEY_ARTIST to artist, NavidromeDownloadWorker.KEY_ALBUM to album))
        .let { waitForNetwork(it) }
        .build()
    androidx.work.WorkManager.getInstance(context).enqueueUniqueWork("navidrome-download-$trackId", androidx.work.ExistingWorkPolicy.KEEP, request)
}
