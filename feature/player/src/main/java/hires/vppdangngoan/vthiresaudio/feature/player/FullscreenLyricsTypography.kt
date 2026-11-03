package hires.vppdangngoan.vthiresaudio.feature.player

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

data class FullscreenLyricsTypography(
    val family: String = "sans",
    val sizeSp: Int = 40,
    val bold: Boolean = true,
) {
    fun normalized() = copy(
        family = family.takeIf { it in setOf("sans", "serif", "mono") } ?: "sans",
        sizeSp = sizeSp.coerceIn(24, 120),
    )

    fun style(base: TextStyle): TextStyle {
        val value = normalized()
        val scale = value.sizeSp / 40f
        return base.copy(
            fontFamily = when (value.family) {
                "serif" -> FontFamily.Serif
                "mono" -> FontFamily.Monospace
                else -> FontFamily.SansSerif
            },
            fontWeight = if (value.bold) FontWeight.Bold else FontWeight.Normal,
            fontSize = (base.fontSize.value * scale).sp,
            lineHeight = (base.lineHeight.value * scale).sp,
        )
    }
}

object FullscreenLyricsFontPreferences {
    const val FAMILY = "fullscreen_font_family"
    const val SIZE = "fullscreen_font_size"
    const val BOLD = "fullscreen_font_bold"
    private val keys = setOf(FAMILY, SIZE, BOLD)
    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE)

    fun read(prefs: SharedPreferences): FullscreenLyricsTypography {
        // Read typed values defensively, including preferences restored from a backup.
        val values = prefs.all
        return FullscreenLyricsTypography(
            values[FAMILY] as? String ?: "sans",
            (values[SIZE] as? Number)?.toInt() ?: 40,
            values[BOLD] as? Boolean ?: true,
        ).normalized()
    }

    fun save(context: Context, value: FullscreenLyricsTypography) {
        val safe = value.normalized()
        preferences(context).edit().putString(FAMILY, safe.family)
            .putInt(SIZE, safe.sizeSp).putBoolean(BOLD, safe.bold).apply()
    }

    @Composable
    fun observe(): FullscreenLyricsTypography {
        val context = LocalContext.current
        val prefs = remember(context) { preferences(context) }
        var value by remember(prefs) { mutableStateOf(read(prefs)) }
        DisposableEffect(prefs) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null || key in keys) value = read(prefs)
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            value = read(prefs)
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return value
    }
}
