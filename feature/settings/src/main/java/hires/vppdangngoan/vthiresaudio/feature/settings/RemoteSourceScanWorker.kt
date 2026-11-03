package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.CancellationException
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog

class RemoteSourceScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.scan { runWork() }

    private suspend fun runWork(): Result {
        val sourceId = inputData.getLong(KEY_SOURCE_ID, -1)
        val config = RemoteSourceStore(applicationContext).load(sourceId)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Không tìm thấy cấu hình nguồn"))
        return try {
            setForeground(createForegroundInfo(config.type.uppercase(), "Đang kết nối và đọc cây thư mục..."))
            setProgress(workDataOf(
                KEY_SCANNED to 0,
                KEY_TOTAL to 0,
                KEY_IMPORTED to 0,
                KEY_SKIPPED to 0,
                KEY_CURRENT to "Đang kết nối ${config.type.uppercase()} và đọc cây thư mục...",
            ))
            val slowMode = applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getString("scan_performance", "slow") != "turbo"
            var lastProgressAt = 0L
            val imported = RemoteMusicScanner(applicationContext, MusicDatabaseProvider.get(applicationContext)).scan(config, slowMode, { TaskControl.isPaused(applicationContext, TaskControl.remote(sourceId)) }) { value ->
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastProgressAt >= 250L || value.scanned >= value.total) {
                    lastProgressAt = now
                    setProgress(workDataOf(
                        KEY_SCANNED to value.scanned, KEY_TOTAL to value.total, KEY_IMPORTED to value.imported,
                        KEY_SKIPPED to value.skipped, KEY_CURRENT to value.current,
                    ))
                    updateNotification(config.type.uppercase(), "Đã quét ${value.scanned}/${value.total} · ${value.current}")
                }
            }
            Result.success(workDataOf(KEY_IMPORTED to imported))
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            DiagnosticLog.record(applicationContext, "remote-scan", error)
            if (runAttemptCount < 2 && error is java.io.IOException) Result.retry()
            else Result.failure(workDataOf(KEY_ERROR to (error.message ?: error.javaClass.simpleName)))
        }
    }

    private fun createForegroundInfo(type: String, text: String): ForegroundInfo {
        ensureChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Quét thư viện $type")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else ForegroundInfo(NOTIFICATION_ID, notification)
    }

    private fun updateNotification(type: String, text: String) {
        val manager = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Quét thư viện $type")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build())
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Quét thư viện mạng", NotificationManager.IMPORTANCE_LOW))
    }

    companion object {
        fun uniqueName(sourceId: Long) = "remote-source-scan-$sourceId"
        const val KEY_SOURCE_ID = "source_id"
        const val KEY_SCANNED = "scanned"
        const val KEY_TOTAL = "total"
        const val KEY_IMPORTED = "imported"
        const val KEY_SKIPPED = "skipped"
        const val KEY_CURRENT = "current"
        const val KEY_ERROR = "error"
        private const val CHANNEL_ID = "remote_scan"
        private const val NOTIFICATION_ID = 2401
    }
}
