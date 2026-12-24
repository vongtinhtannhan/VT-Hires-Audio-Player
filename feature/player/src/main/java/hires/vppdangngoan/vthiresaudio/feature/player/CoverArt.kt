package hires.vppdangngoan.vthiresaudio.feature.player

import android.util.LruCache
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Decode only a display-sized RGB_565 bitmap. Album art can be tens of
 * megapixels even when its compressed byte array is small; decoding it at the
 * original dimensions is enough to kill common 2 GB automotive head units.
 */
@Composable
internal fun FallbackCover(modifier: Modifier, title: String?, artist: String?, album: String?, codec: String?, compact: Boolean) {
    val seed = (title.orEmpty() + artist.orEmpty()).hashCode()
    val first = Color(0xFF251B47 + (seed and 0x00101010))
    val second = Color(0xFF0B7285 + ((seed ushr 8) and 0x000F0F0F))
    Box(modifier.background(Brush.linearGradient(listOf(first, second))).padding(if (compact) 5.dp else 18.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("VTHIRES", color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.labelSmall)
                Text("♫", color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.titleMedium)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(title?.takeIf { it.isNotBlank() } ?: tr("Không rõ tên", "Unknown title"), color = Color.White, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.headlineSmall, maxLines = if (compact) 2 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact) Text(artist?.takeIf { it.isNotBlank() } ?: tr("Không rõ nghệ sĩ", "Unknown artist"), color = Color.White.copy(alpha = .86f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact && !album.isNullOrBlank()) Text(album, color = Color.White.copy(alpha = .68f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact) Text(codec.orEmpty().uppercase().ifBlank { "AUDIO" }, color = Color.White.copy(alpha = .62f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
internal fun rememberCoverRotation(enabled: Boolean): androidx.compose.runtime.State<Float>? {
    if (!enabled) return null
    val transition = rememberInfiniteTransition(label = "cover rotation")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cover angle",
    )
}

/** Small process-local cache: prevents MiniPlayer/NowPlaying from rereading the same cover on every recomposition. */
internal object ArtworkMemoryCache {
    // LruCache's default size is entry count, so explicitly measure bytes.
    private val cache = object : LruCache<Long, ByteArray>(12 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: ByteArray): Int = value.size
    }
    @Synchronized fun get(id: Long): ByteArray? = cache.get(id)
    @Synchronized fun put(id: Long, bytes: ByteArray) {
        if (bytes.size <= 2 * 1024 * 1024) cache.put(id, bytes)
    }
}

internal const val MINI_ARTWORK_MAX_EDGE = 192
internal const val NOW_PLAYING_ARTWORK_MAX_EDGE = 768
