package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun BottomPlaybackProgress(
    controller: PlaybackController,
    visualMode: Boolean,
    vietnamese: Boolean,
    modifier: Modifier = Modifier,
) {
    val identity by remember(controller) {
        controller.snapshot.map { it.currentUri to it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(null to false)
    val progress = controller.progress.collectAsStateWithLifecycle()
    val duration by remember(progress) { derivedStateOf { progress.value.durationMs } }
    if (identity.first == null) return
    NeonSeekBar(
        trackKey = identity.first,
        position = { progress.value.positionMs },
        duration = duration,
        isPlaying = identity.second,
        visualMode = visualMode,
        vietnamese = vietnamese,
        onSeek = controller::seekTo,
        modifier = modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)),
    )
}

/** A thin visual rail with a larger touch area. Commit once on release, including on NAS. */
@Composable
fun NeonSeekBar(
    trackKey: String?,
    position: () -> Long,
    duration: Long,
    isPlaying: Boolean,
    visualMode: Boolean,
    vietnamese: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var preview by remember(trackKey) { mutableStateOf<Long?>(null) }
    val latestSeek by rememberUpdatedState(onSeek)
    val latestPosition by rememberUpdatedState(position)
    val enabled = trackKey != null && duration > 0
    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurface.copy(alpha = .17f)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // No animation when effects are off, paused, or the activity is in the background.
    val hue = if (visualMode && isPlaying && lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        rememberInfiniteTransition(label = "seek neon").animateFloat(
            0f, 360f, infiniteRepeatable(tween(8_000, easing = LinearEasing)), label = "neon hue",
        )
    } else null
    Canvas(
        modifier.fillMaxWidth().height(32.dp).padding(horizontal = 16.dp)
            .semantics {
                contentDescription = if (vietnamese) "Tiến trình ca khúc" else "Song progress"
                val current = preview ?: latestPosition()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    if (duration > 0) (current.toDouble() / duration).toFloat().coerceIn(0f, 1f) else 0f,
                    0f..1f,
                )
                if (!enabled) disabled()
                else setProgress { fraction ->
                    latestSeek((fraction.coerceIn(0f, 1f) * duration).toLong())
                    true
                }
            }
            // Position ticks must not restart a gesture while the finger is held down.
            .pointerInput(trackKey, duration, enabled) {
                if (!enabled) return@pointerInput
                try {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        fun seekPosition(x: Float) =
                            (x.toDouble() / size.width.coerceAtLeast(1) * duration)
                                .toLong().coerceIn(0L, duration)
                        preview = seekPosition(down.position.x)
                        var released = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            preview = seekPosition(change.position.x)
                            change.consume()
                            if (!change.pressed) { released = true; break }
                        }
                        if (released) preview?.let(latestSeek)
                        preview = null
                    }
                } finally { preview = null }
            },
    ) {
        val fraction = if (duration > 0) ((preview ?: latestPosition()).toDouble() / duration).toFloat().coerceIn(0f, 1f) else 0f
        val x = fraction * size.width
        val y = size.height / 2
        val color = if (visualMode) Color.hsv(hue?.value ?: 265f, .62f, 1f) else primary
        val endColor = if (visualMode) Color.hsv(((hue?.value ?: 265f) + 75f) % 360f, .65f, 1f) else primary
        drawLine(inactive, Offset(0f, y), Offset(size.width, y), 3.dp.toPx(), StrokeCap.Round)
        if (enabled) {
            val brush = Brush.horizontalGradient(listOf(color, endColor), endX = size.width.coerceAtLeast(1f))
            drawLine(brush, Offset(0f, y), Offset(x, y), 9.dp.toPx(), StrokeCap.Round, alpha = .13f)
            drawLine(brush, Offset(0f, y), Offset(x, y), 3.dp.toPx(), StrokeCap.Round)
            val center = Offset(x, y)
            drawCircle(endColor.copy(alpha = .12f), 13.dp.toPx(), center)
            drawCircle(endColor.copy(alpha = .26f), 8.dp.toPx(), center)
            drawCircle(endColor, (if (preview != null) 5.5f else 4f).dp.toPx(), center)
            drawCircle(Color.White, 1.8.dp.toPx(), center)
        }
    }
}
