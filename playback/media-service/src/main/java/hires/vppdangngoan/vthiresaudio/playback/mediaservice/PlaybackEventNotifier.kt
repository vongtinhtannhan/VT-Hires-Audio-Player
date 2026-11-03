package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import java.util.concurrent.ConcurrentHashMap

/** Posts throttled user-visible playback state and route notifications. */
class PlaybackEventNotifier(context: Context) {
    private val context = context.applicationContext
    private val lastShown = ConcurrentHashMap<String, Long>()
    private val manager = requireNotNull(context.getSystemService(NotificationManager::class.java))

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "Playback events", NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    fun show(key: String, title: String, message: String, cooldownMs: Long = 10_000L) {
        val now = System.currentTimeMillis()
        val previous = lastShown[key]
        if (previous != null && now - previous < cooldownMs) return
        lastShown[key] = now

        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setAutoCancel(true)
            .build()

        runCatching { manager.notify(NOTIFICATION_ID, notification) }
    }

    private companion object {
        const val CHANNEL = "playback_events"
        const val NOTIFICATION_ID = 7101
    }
}
