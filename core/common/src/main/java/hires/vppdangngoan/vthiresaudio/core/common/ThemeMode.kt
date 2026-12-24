package hires.vppdangngoan.vthiresaudio.core.common

import android.content.SharedPreferences

/** Light, dark, or whatever the phone uses (`theme_mode` in `app_preferences`). */
enum class ThemeMode(val key: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    /** Also keeps `dark_theme`, which backups read by older versions rely on. */
    fun write(prefs: SharedPreferences) {
        prefs.edit().putString(KEY, key).apply { if (this@ThemeMode != SYSTEM) putBoolean(KEY_DARK, this@ThemeMode == DARK) }.apply()
    }

    companion object {
        const val KEY = "theme_mode"
        const val KEY_DARK = "dark_theme"
        const val KEY_PURE_BLACK = "pure_black"

        /** Without a stored mode, the light/dark switch of earlier versions decides (dark by default). */
        fun read(prefs: SharedPreferences): ThemeMode = entries.firstOrNull { it.key == prefs.getString(KEY, null) }
            ?: if (prefs.getBoolean(KEY_DARK, true)) DARK else LIGHT
    }
}
