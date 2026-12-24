package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

@Composable
internal fun NowPlayingLyricPreview(lyric: String?, translation: String?, positionMs: Long = 0L, lineStartMs: Long? = null, lineEndMs: Long? = null) {
    if (lyric.isNullOrBlank() && translation.isNullOrBlank()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
        if (visualMode && !lyric.isNullOrBlank()) {
            val words = lyric.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val fraction = if (lineStartMs != null && lineEndMs != null && lineEndMs > lineStartMs) {
                ((positionMs + KARAOKE_LEAD_MS - lineStartMs).toFloat() / (lineEndMs - lineStartMs)).coerceIn(0f, 1f)
            } else 0f
            val highlighted = (fraction * words.size).toInt().coerceIn(0, words.size)
            Text(buildAnnotatedString {
                words.forEachIndexed { index, word ->
                    withStyle(androidx.compose.ui.text.SpanStyle(color = if (index < highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)) { append(word) }
                    if (index < words.lastIndex) append(" ")
                }
            }, style = MaterialTheme.typography.titleLarge, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            Text(lyric.orEmpty(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (!translation.isNullOrBlank()) Text(translation, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (!translation.isNullOrBlank()) GoogleTranslateAttribution()
    }
}

@Composable
internal fun FullscreenLyricsDialog(lines: List<LrcLine>, translated: List<LrcLine>, plainTranslation: List<String>, activeIndex: Int, positionMs: Long, durationMs: Long, artwork: androidx.compose.ui.graphics.ImageBitmap?, title: String?, artist: String?, fileInfo: String, onDismiss: () -> Unit) {
    val lyricFont = FullscreenLyricsFontPreferences.observe()
    val typography = MaterialTheme.typography
    val currentStyle = remember(lyricFont, typography) { lyricFont.style(typography.displayMedium) }
    val otherStyle = remember(lyricFont, typography) { lyricFont.style(typography.headlineSmall) }
    val translationStyle = remember(lyricFont, typography) { lyricFont.style(typography.titleMedium) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val currentLine = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(activeIndex, lyricFont) {
            if (activeIndex in lines.indices) currentLine.bringIntoView()
        }
        val dialogView = androidx.compose.ui.platform.LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow) {
            // Keep the display awake only while the full-screen lyric surface is open.
            dialogView.keepScreenOn = true
            dialogWindow?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (dialogWindow != null) {
                WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
                // Không gọi setStatusBarColor/setNavigationBarColor (deprecated ở API 35):
                // surface dialog đã nền đen và system bars bị ẩn ngay bên dưới.
                WindowInsetsControllerCompat(dialogWindow, dialogView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose {
                dialogView.keepScreenOn = false
                dialogWindow?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (dialogWindow != null) {
                    WindowInsetsControllerCompat(dialogWindow, dialogView).show(WindowInsetsCompat.Type.systemBars())
                    WindowCompat.setDecorFitsSystemWindows(dialogWindow, true)
                }
            }
        }
        Surface(Modifier.fillMaxSize().clickable { onDismiss() }, color = Color.Black) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1440), Color(0xFF07080D), Color(0xFF2A0F24))))) {
            Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 112.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val indexes = listOf(activeIndex - 1, activeIndex, activeIndex + 1, activeIndex + 2)
                indexes.forEach { index ->
                    val line = lines.getOrNull(index) ?: return@forEach
                    val translatedLine = translated.minByOrNull { kotlin.math.abs(it.timeMs - line.timeMs) }?.text ?: plainTranslation.getOrNull(index)
                    val current = index == activeIndex
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = if (current) 14.dp else 8.dp).then(if (current) Modifier.bringIntoViewRequester(currentLine) else Modifier)) {
                        val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
                        if (visualMode && current) {
                            KaraokeLineText(line.text, currentStyle, Color.White, LyricKaraokeColor, positionMs, line.timeMs, karaokeLineEnd(lines, index, durationMs), line.words)
                        } else {
                            Text(line.text, style = if (current) currentStyle else otherStyle, color = if (current) Color.White else Color.White.copy(alpha = .5f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        if (!translatedLine.isNullOrBlank()) Text(translatedLine, style = if (current) otherStyle else translationStyle, color = if (current) LyricTranslationColor else LyricTranslationColor.copy(alpha = .52f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
                    }
                }
                if (translated.isNotEmpty() || plainTranslation.isNotEmpty()) GoogleTranslateAttribution(Modifier.padding(top = 8.dp), onDark = true)
            }
            Row(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (artwork != null) androidx.compose.foundation.Image(artwork, tr("Ảnh bìa album", "Album artwork"), Modifier.size(64.dp).shadow(12.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(title ?: tr("Chưa phát bài nào", "Nothing playing"), color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(artist.orEmpty(), color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    Text(fileInfo, color = LyricTranslationColor, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            }
        }
    }
}

@Composable
internal fun KaraokeLineText(text: String, style: androidx.compose.ui.text.TextStyle, activeColor: Color, inactiveColor: Color, positionMs: Long, startMs: Long, endMs: Long?, timedWords: List<LyricWord>? = null) {
    if (!timedWords.isNullOrEmpty()) {
        // Enhanced LRC: each word lights up at its own time instead of an even split of the line.
        Text(buildAnnotatedString {
            timedWords.forEach { word ->
                val target = if (positionMs + KARAOKE_WORD_LEAD_MS >= word.startMs) activeColor else inactiveColor.copy(alpha = .55f)
                val animatedColor by androidx.compose.animation.animateColorAsState(target, androidx.compose.animation.core.tween(120), label = "karaoke-timed-word")
                withStyle(androidx.compose.ui.text.SpanStyle(color = animatedColor)) { append(word.text) }
            }
        }, style = style, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        return
    }
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val fraction = if (endMs != null && endMs > startMs) ((positionMs + KARAOKE_LEAD_MS - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f) else 0f
    val completed = (fraction * words.size).coerceIn(0f, words.size.toFloat())
    Text(buildAnnotatedString {
        words.forEachIndexed { index, word ->
            val target = if (index + 1 <= completed) activeColor else inactiveColor.copy(alpha = .55f)
            val animatedColor by androidx.compose.animation.animateColorAsState(target, androidx.compose.animation.core.tween(180), label = "karaoke-word")
            withStyle(androidx.compose.ui.text.SpanStyle(color = animatedColor)) { append(word) }
            if (index < words.lastIndex) append(" ")
        }
    }, style = style, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

internal const val KARAOKE_LEAD_MS = 500L
/** Timed words already carry exact starts, so only a frame or two of lead hides the UI latency. */
internal const val KARAOKE_WORD_LEAD_MS = 60L
internal const val KARAOKE_MAX_LINE_MS = 3_500L

internal fun karaokeLineEnd(lines: List<LrcLine>, index: Int, durationMs: Long): Long? {
    val start = lines.getOrNull(index)?.timeMs ?: return null
    val next = lines.getOrNull(index + 1)?.timeMs
    val naturalEnd = next ?: durationMs.takeIf { it > start } ?: return null
    // A large gap usually means the end of a lyric section or an instrumental
    // break. Do not stretch the last line of that section across the silence.
    return minOf(naturalEnd, start + KARAOKE_MAX_LINE_MS)
}

internal val LyricTranslationColor = Color(0xFFF5C451)
internal val LyricKaraokeColor = Color(0xFFC9BFFF)
