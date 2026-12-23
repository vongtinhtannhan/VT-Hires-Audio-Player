package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeSyncRepository
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog

class NavidromeSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.scan { runWork() }

    private suspend fun runWork(): Result {
        val server = inputData.getString(KEY_SERVER).orEmpty()
        val username = inputData.getString(KEY_USERNAME).orEmpty()
        val password = NavidromeCredentialStore(applicationContext).passwordForBackgroundWork()
        if (server.isBlank() || username.isBlank() || password.isBlank()) {
            return Result.failure(workDataOf(KEY_ERROR to "Thiếu thông tin đăng nhập. Mở lại Cài đặt Navidrome và lưu lại."))
        }
        hires.vppdangngoan.vthiresaudio.core.common.promoteToForeground(this, 2402, "Đang đồng bộ Navidrome")
        return try {
            val imported = NavidromeSyncRepository(MusicDatabaseProvider.get(applicationContext), applicationContext).sync(server, username, password, { TaskControl.isPaused(applicationContext, TaskControl.NAVIDROME) }) { progress ->
                setProgress(workDataOf(
                    KEY_STAGE to progress.stage,
                    KEY_ALBUM_INDEX to progress.albumIndex,
                    KEY_TOTAL_ALBUMS to progress.totalAlbums,
                    KEY_IMPORTED to progress.importedTracks,
                    KEY_CURRENT_ALBUM to progress.currentAlbum,
                    KEY_CURRENT_TRACK to progress.currentTrack,
                    KEY_COVERS to progress.covers,
                    KEY_LYRICS to progress.lyrics,
                ))
            }
            Result.success(workDataOf(KEY_IMPORTED to imported))
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            DiagnosticLog.record(applicationContext, "navidrome-sync", error)
            if (runAttemptCount < hires.vppdangngoan.vthiresaudio.source.navidrome.MAX_NETWORK_RETRIES && hires.vppdangngoan.vthiresaudio.source.navidrome.isTemporaryNetworkError(error)) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to readableError(error)))
        }
    }

    private fun readableError(error: Throwable): String = when {
        error.hasCause<UnknownHostException>() -> "Không phân giải được địa chỉ máy chủ. Kiểm tra Wi-Fi/DNS rồi thử lại."
        else -> error.message ?: error.javaClass.simpleName
    }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean = generateSequence(this) { it.cause }.any { it is T }

    companion object {
        const val UNIQUE_WORK = "navidrome-library-sync"
        const val KEY_SERVER = "server"
        const val KEY_USERNAME = "username"
        const val KEY_STAGE = "stage"
        const val KEY_ALBUM_INDEX = "album_index"
        const val KEY_TOTAL_ALBUMS = "total_albums"
        const val KEY_IMPORTED = "imported"
        const val KEY_CURRENT_ALBUM = "current_album"
        const val KEY_CURRENT_TRACK = "current_track"
        const val KEY_COVERS = "covers"
        const val KEY_LYRICS = "lyrics"
        const val KEY_ERROR = "error"
    }
}
