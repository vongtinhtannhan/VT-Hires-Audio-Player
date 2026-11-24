package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context

/** The in-app language switch, readable from services and workers that have no UI state. */
object AppLanguage {
    fun isVietnamese(context: Context): Boolean =
        context.applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getBoolean("vietnamese", true)

    fun text(context: Context, vietnamese: String, english: String): String =
        if (isVietnamese(context)) vietnamese else english
}
