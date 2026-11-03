package hires.vppdangngoan.vthiresaudio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.feature.player.FullscreenLyricsFontPreferences
import hires.vppdangngoan.vthiresaudio.feature.player.FullscreenLyricsTypography
import kotlin.math.roundToInt

@Composable
fun LyricsFontSettings(vi: Boolean) {
    val context = LocalContext.current
    val saved = FullscreenLyricsFontPreferences.observe()
    var size by remember(saved.sizeSp) { mutableFloatStateOf(saved.sizeSp.toFloat()) }
    val preview = saved.copy(sizeSp = size.roundToInt())
    SettingsSectionLabel(if (vi) "Lyric toàn màn hình" else "Fullscreen lyrics")
    SettingsGroup {
        SettingsBlock {
            Text(if (vi) "Kiểu chữ" else "Font family", style = MaterialTheme.typography.titleSmall)
            SettingsSegmented(
                listOf("sans" to (if (vi) "Không chân" else "Sans"), "serif" to (if (vi) "Có chân" else "Serif"), "mono" to "Mono"),
                saved.family,
            ) { FullscreenLyricsFontPreferences.save(context, saved.copy(family = it)) }
        }
        SettingsDivider()
        SettingsBlock {
            Text(if (vi) "Cỡ chữ: ${size.roundToInt()} sp" else "Font size: ${size.roundToInt()} sp")
            Slider(
                value = size,
                onValueChange = { size = it },
                onValueChangeFinished = { FullscreenLyricsFontPreferences.save(context, saved.copy(sizeSp = size.roundToInt())) },
                valueRange = 24f..120f,
                steps = 95,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = if (vi) "Cỡ chữ lyric toàn màn hình" else "Fullscreen lyric font size" },
            )
        }
        SettingsDivider()
        SettingsSwitchRow(if (vi) "Chữ đậm" else "Bold text", checked = saved.bold) {
            FullscreenLyricsFontPreferences.save(context, saved.copy(bold = it))
        }
        SettingsDivider()
        SettingsBlock {
            Text(if (vi) "Xem trước" else "Preview", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(if (vi) "Lời hát ngân vang" else "Let the music play", style = preview.style(MaterialTheme.typography.displayMedium))
                Text(if (vi) "Bản dịch hiển thị bên dưới" else "Translation appears below", style = preview.style(MaterialTheme.typography.headlineSmall), color = MaterialTheme.colorScheme.primary)
            }
            Text(if (vi) "Chỉ áp dụng cho lời gốc và bản dịch trong lyric toàn màn hình." else "Applies to original lyrics and translations in fullscreen only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = {
                size = 40f
                FullscreenLyricsFontPreferences.save(context, FullscreenLyricsTypography())
            }) { Text(if (vi) "Khôi phục phông mặc định" else "Reset lyric font") }
        }
    }
}
