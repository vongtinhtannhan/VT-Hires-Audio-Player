package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onOpenQueue: (() -> Unit)? = null, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val track = rememberCurrentTrack(database, snapshot.currentUri)
    val artworkBytes = produceState<ByteArray?>(null, snapshot.currentUri, track?.artworkId, snapshot.artworkData) {
        value = withContext(Dispatchers.IO) {
                track?.artworkId?.let { ArtworkMemoryCache.get(it) ?: hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(it))?.also { bytes -> ArtworkMemoryCache.put(it, bytes) } }
        } ?: snapshot.artworkData?.takeIf { it.size <= hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder.MAX_UI_BYTES }
    }.value
    val artworkBitmap = rememberDecodedArtwork(artworkBytes, MINI_ARTWORK_MAX_EDGE)
    val artwork = remember(artworkBitmap) { artworkBitmap?.asImageBitmap() }
    DisposableEffect(ownedController) { onDispose { ownedController?.release() } }

    val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
    val isPlaying = snapshot.isPlaying
    val currentRotation = rememberCoverRotation(isPlaying && visualMode)
    val scheme = MaterialTheme.colorScheme
    val miniShape = RoundedCornerShape(24.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .shadow(14.dp, miniShape, ambientColor = scheme.primary.copy(alpha = .22f), spotColor = scheme.primary.copy(alpha = .32f))
            .clip(miniShape)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .14f), Color.White.copy(alpha = .03f))), miniShape)
            .clickable(enabled = onClick != null) { onClick?.invoke() },
        color = scheme.surfaceContainerHigh,
    ) {
        Box {
            // Accent wash bleeding in from the artwork side gives the bar its sheen.
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(scheme.primary.copy(alpha = .20f), scheme.tertiary.copy(alpha = .06f), Color.Transparent))))
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).then(if (visualMode) Modifier.clip(androidx.compose.foundation.shape.CircleShape).graphicsLayer { rotationZ = currentRotation?.value ?: 0f } else Modifier.clip(RoundedCornerShape(14.dp))).background(scheme.primary.copy(alpha = .25f)), contentAlignment = Alignment.Center) {
                    if (artwork != null) {
                        androidx.compose.foundation.Image(artwork, contentDescription = tr("Ảnh bìa album", "Album artwork"), modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        if (visualMode) {
                            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(scheme.surfaceContainerHigh))
                            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color.White.copy(alpha=0.2f), Color.Transparent, Color.White.copy(alpha=0.2f), Color.Transparent, Color.White.copy(alpha=0.2f)))))
                        }
                    } else {
                        FallbackCover(Modifier.fillMaxSize(), snapshot.currentTitle, snapshot.currentArtist, null, snapshot.codec, compact = true)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(snapshot.currentTitle ?: tr("Chưa phát bài nào", "Nothing playing"), style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(snapshot.errorMessage ?: listOfNotNull(snapshot.sourceLabel, snapshot.transportLabel).joinToString(" · ").ifBlank { snapshot.currentArtist.orEmpty() }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = if (snapshot.errorMessage != null) scheme.error else scheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniPlayerProgressText(controller)
                        Text(if (snapshot.aac128Requested) "AAC · 128 kbps" else "${formatLabel(snapshot.codec)} · ${shortSampleRate(snapshot.sampleRate)} · ${snapshot.bitDepth?.let { "${it}bit" } ?: "—"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, color = scheme.primary, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(scheme.primary.copy(alpha = .12f)).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = controller::previous, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.SkipPrevious, tr("Bài trước", "Previous"), tint = scheme.onSurface) }
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)))
                            .clickable(enabled = snapshot.currentIndex >= 0) { if (snapshot.isPlaying) controller.pause() else controller.play() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (snapshot.isPlaying) tr("Tạm dừng", "Pause") else tr("Phát", "Play"), tint = scheme.onPrimary, modifier = Modifier.size(26.dp)) }
                    IconButton(onClick = controller::next, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.SkipNext, tr("Bài sau", "Next"), tint = scheme.onSurface) }
                    IconButton(onClick = { onOpenQueue?.invoke() }, enabled = onOpenQueue != null && snapshot.queue.isNotEmpty(), modifier = Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, tr("Hàng đợi", "Queue"), tint = scheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
fun MiniPlayerProgressText(controller: PlaybackController) {
    val text by remember(controller) {
        controller.progress.map { "${formatTime(it.positionMs)} / ${formatTime(it.durationMs)}" }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle("0:00 / 0:00")
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
