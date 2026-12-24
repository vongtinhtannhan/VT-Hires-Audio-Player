package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/**
 * Google's own "powered by Google Translate" badge, required next to translated text (ML Kit
 * translation terms). Do not tint, fade or redraw it.
 */
@Composable
internal fun GoogleTranslateAttribution(modifier: Modifier = Modifier, onDark: Boolean = MaterialTheme.colorScheme.surface.luminance() < .5f) {
    Image(
        painterResource(if (onDark) R.drawable.google_translate_white else R.drawable.google_translate_color),
        contentDescription = "powered by Google Translate",
        modifier = modifier.height(16.dp),
    )
}
