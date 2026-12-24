package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController

/**
 * Seek bar of Now Playing: the song's real waveform when it is known, otherwise a plain rail.
 * Tap, or drag and release, to seek once. [position] is read while drawing only, so progress ticks
 * neither recompose the screen nor restart a gesture.
 */
@Composable
fun PlayerSeekBar(
    position: () -> Long,
    duration: Long,
    trackKey: String?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    waveform: FloatArray? = null,
    onPreview: (Long?) -> Unit = {},
) {
    var preview by remember(trackKey) { mutableStateOf<Long?>(null) }
    val latestSeek by rememberUpdatedState(onSeek)
    val latestPreview by rememberUpdatedState(onPreview)
    val latestPosition by rememberUpdatedState(position)
    val enabled = trackKey != null && duration > 0
    val played = MaterialTheme.colorScheme.primary
    val waiting = MaterialTheme.colorScheme.onSurface.copy(alpha = .28f)
    // The bars grow out of the rail, so a waveform that arrives late does not jump in.
    val grown by animateFloatAsState(if (waveform != null) 1f else 0f, tween(350), label = "waveform")
    val label = tr("Tiến trình ca khúc", "Song progress")
    // One percent steps: a semantics update for every tick would keep screen readers busy.
    val percent by remember(trackKey, duration, enabled) { derivedStateOf { if (enabled) ((preview ?: latestPosition()) * 100 / duration).toInt().coerceIn(0, 100) else 0 } }
    fun show(value: Long?) { preview = value; latestPreview(value) }
    Canvas(
        modifier.fillMaxWidth().height(52.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                if (enabled) setProgress { fraction -> latestSeek((fraction.coerceIn(0f, 1f) * duration).toLong()); true } else disabled()
            }
            .pointerInput(trackKey, duration) {
                if (enabled) detectTapGestures { latestSeek(timeAt(it.x, size.width, duration)) }
            }
            .pointerInput(trackKey, duration) {
                if (enabled) detectHorizontalDragGestures(
                    onDragStart = { show(timeAt(it.x, size.width, duration)) },
                    onDragCancel = { show(null) },
                    onDragEnd = { preview?.let(latestSeek); show(null) },
                ) { change, _ ->
                    change.consume()
                    show(timeAt(change.position.x, size.width, duration))
                }
            },
    ) {
        val fraction = if (enabled) ((preview ?: latestPosition()).toFloat() / duration).coerceIn(0f, 1f) else 0f
        val middle = size.height / 2
        val edge = fraction * size.width
        if (waveform == null || grown == 0f) {
            drawLine(waiting, Offset(0f, middle), Offset(size.width, middle), 4.dp.toPx(), StrokeCap.Round)
            if (enabled) {
                drawLine(played, Offset(0f, middle), Offset(edge, middle), 4.dp.toPx(), StrokeCap.Round)
                drawCircle(played, (if (preview != null) 9 else 7).dp.toPx(), Offset(edge, middle))
            }
            return@Canvas
        }
        val step = size.width / waveform.size
        val width = step * .62f
        val radius = CornerRadius(width / 2)
        waveform.forEachIndexed { index, level ->
            val height = 4.dp.toPx() + (size.height - 4.dp.toPx()) * level * grown
            val left = index * step
            val top = Offset(left, middle - height / 2)
            drawRoundRect(if (left + width <= edge) played else waiting, top, Size(width, height), radius)
            // The bar being played fills from the left instead of switching colour at once.
            if (left < edge && left + width > edge) drawRoundRect(played, top, Size(edge - left, height), radius)
        }
        if (preview != null) drawLine(played, Offset(edge, 0f), Offset(edge, size.height), 2.dp.toPx(), StrokeCap.Round)
    }
}

private fun timeAt(x: Float, width: Int, duration: Long): Long =
    (x.toDouble() / width.coerceAtLeast(1) * duration).toLong().coerceIn(0L, duration)

/** Seek bar with the elapsed (or aimed at) and total time under it. */
@Composable
internal fun NowPlayingSeekSection(controller: PlaybackController, trackKey: String?, waveform: FloatArray?, modifier: Modifier = Modifier) {
    val progress = controller.progress.collectAsStateWithLifecycle()
    val duration by remember(progress) { derivedStateOf { progress.value.durationMs } }
    var preview by remember(trackKey) { mutableStateOf<Long?>(null) }
    val elapsed by remember(progress, trackKey) { derivedStateOf { formatTime(preview ?: progress.value.positionMs) } }
    Column(modifier.fillMaxWidth()) {
        PlayerSeekBar({ progress.value.positionMs }, duration, trackKey, controller::seekTo, waveform = waveform, onPreview = { preview = it })
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(elapsed, color = if (preview != null) MaterialTheme.colorScheme.primary else muted, style = MaterialTheme.typography.labelMedium)
            Text(formatTime(duration), color = muted, style = MaterialTheme.typography.labelMedium)
        }
    }
}
