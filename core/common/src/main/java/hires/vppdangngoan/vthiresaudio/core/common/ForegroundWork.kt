package hires.vppdangngoan.vthiresaudio.core.common

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import kotlinx.coroutines.CancellationException

private const val CHANNEL_ID = "background_tasks"

/**
 * A regular worker is stopped after about 10 minutes, which a large library easily exceeds.
 * Android may refuse the promotion while the app is in the background; the work then
 * continues with the normal limit instead of failing.
 */
suspend fun promoteToForeground(worker: CoroutineWorker, notificationId: Int, title: String) {
    val context = worker.applicationContext
    try {
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Tác vụ nền", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
        worker.setForeground(
            if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(notificationId, notification),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        DiagnosticLog.record(context, "foreground-work", error)
    }
}
