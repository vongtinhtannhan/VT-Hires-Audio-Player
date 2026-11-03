package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import kotlinx.coroutines.delay

object TaskControl {
    private const val PREFS = "background_task_control"
    fun isPaused(context: Context, key: String): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, false)
    fun setPaused(context: Context, key: String, paused: Boolean) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(key, paused).apply()
    suspend fun awaitIfPaused(context: Context, key: String) { while (isPaused(context, key)) delay(400) }
    const val NAVIDROME = "navidrome"
    const val LYRICS_DOWNLOAD = "lyrics_download"
    const val LYRICS_TRANSLATE = "lyrics_translate"
    const val SMART_CACHE = "smart_cache"
    fun remote(sourceId: Long) = "remote_$sourceId"
}
