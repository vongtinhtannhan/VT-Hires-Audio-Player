package hires.vppdangngoan.vthiresaudio.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.neumorphism(
    isDarkTheme: Boolean,
    cornerRadius: Dp = 12.dp,
    blurRadius: Dp = 8.dp,
    offsetX: Dp = 4.dp,
    offsetY: Dp = 4.dp
) = composed {
    val visualMode = LocalVisualMode.current
    if (!visualMode) return@composed this
    // Pixel 6 Pro's current Mali driver has crashed in RenderThread while
    // rasterizing blurred software shadows. Keep visual mode lightweight.
    this
}

fun Modifier.gradientBackground(
    colors: List<Color> = listOf(GradientAccentStart, GradientAccentMid, GradientAccentEnd)
) = this.background(Brush.linearGradient(colors))
