package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.content.SharedPreferences

data class FloatingLyricsStyle(val sizeSp: Int = 24, val transparency: Int = 35, val color: String = "#FFFFFF") {
    fun normalized() = copy(sizeSp = sizeSp.coerceIn(12, 120), transparency = transparency.coerceIn(0, 100),
        color = color.takeIf { it.matches(Regex("#[0-9a-fA-F]{6}")) } ?: "#FFFFFF")
}

object FloatingLyricsPreferences {
    const val ENABLED = "floating_enabled"
    const val SIZE = "floating_font_size"
    const val TRANSPARENCY = "floating_background_transparency"
    const val COLOR = "floating_text_color"
    fun preferences(context: Context): SharedPreferences = context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE)
    fun read(prefs: SharedPreferences): FloatingLyricsStyle = prefs.all.let {
        FloatingLyricsStyle((it[SIZE] as? Number)?.toInt() ?: 24,
            (it[TRANSPARENCY] as? Number)?.toInt() ?: 35, it[COLOR] as? String ?: "#FFFFFF").normalized()
    }
    fun save(context: Context, value: FloatingLyricsStyle) {
        val safe = value.normalized()
        preferences(context).edit().putInt(SIZE, safe.sizeSp).putInt(TRANSPARENCY, safe.transparency)
            .putString(COLOR, safe.color).apply()
    }
}
