package hires.vppdangngoan.vthiresaudio

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.FloatingLyricsPreferences as Floating
import kotlin.math.roundToInt

@Composable
fun FloatingLyricsSettings(vi: Boolean) {
    val context = LocalContext.current
    val prefs = remember(context) { Floating.preferences(context) }
    var style by remember { mutableStateOf(Floating.read(prefs)) }
    var enabled by remember { mutableStateOf(prefs.all[Floating.ENABLED] == true) }
    var permitted by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var error by remember { mutableStateOf<String?>(null) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            style = Floating.read(prefs); enabled = prefs.all[Floating.ENABLED] == true
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permitted = Settings.canDrawOverlays(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        permitted = Settings.canDrawOverlays(context)
        if (permitted) prefs.edit().putBoolean(Floating.ENABLED, true).apply()
    }
    var size by remember(style.sizeSp) { mutableFloatStateOf(style.sizeSp.toFloat()) }
    var transparency by remember(style.transparency) { mutableFloatStateOf(style.transparency.toFloat()) }
    var customColor by remember(style.color) { mutableStateOf(style.color) }
    SettingsSectionLabel(if (vi) "Lyric nổi trên ứng dụng khác" else "Floating lyrics")
    SettingsGroup {
        SettingsSwitchRow(if (vi) "Bật lyric nổi" else "Enable floating lyrics", checked = enabled && permitted) { value ->
            if (!value || Settings.canDrawOverlays(context)) prefs.edit().putBoolean(Floating.ENABLED, value).apply()
            else try {
                permission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
            } catch (_: RuntimeException) { error = if (vi) "Không mở được trang cấp quyền. Hãy cấp quyền Hiển thị trên ứng dụng khác trong cài đặt Android." else "Allow display over other apps in Android settings." }
        }
        SettingsBlock {
            Text(if (vi) "Hiện khi có bài hát trong phiên phát. Kéo tiêu đề để di chuyển, bấm × để tắt. Lời có thời gian sẽ chạy theo bài; lời thường có thể cuộn." else "Appears during playback. Drag the title to move; × turns it off. Timed lyrics follow playback; plain lyrics can be scrolled.", style = MaterialTheme.typography.bodySmall)
            if (!permitted) Text(if (vi) "Cần quyền Hiển thị trên ứng dụng khác." else "Display over other apps permission is required.")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        SettingsDivider()
        SettingsBlock {
            Text(if (vi) "Cỡ chữ popup: ${size.roundToInt()} sp" else "Popup font size: ${size.roundToInt()} sp")
            Slider(size, { size = it }, onValueChangeFinished = { Floating.save(context, style.copy(sizeSp = size.roundToInt())) },
                valueRange = 12f..120f, steps = 107,
                modifier = Modifier.semantics { contentDescription = "Floating lyric font size" })
            Text(if (vi) "Độ trong suốt nền: ${transparency.roundToInt()}%" else "Background transparency: ${transparency.roundToInt()}%")
            Slider(transparency, { transparency = it }, onValueChangeFinished = { Floating.save(context, style.copy(transparency = transparency.roundToInt())) },
                valueRange = 0f..100f, steps = 99,
                modifier = Modifier.semantics { contentDescription = "Floating lyric background transparency" })
        }
        SettingsDivider()
        SettingsBlock {
            Text(if (vi) "Màu chữ" else "Text color")
            SettingsSegmented(listOf("#FFFFFF" to (if (vi) "Trắng" else "White"), "#FFE066" to (if (vi) "Vàng" else "Yellow"), "#66FFFF" to "Cyan", "#000000" to (if (vi) "Đen" else "Black")), style.color) {
                Floating.save(context, style.copy(color = it))
            }
            OutlinedTextField(customColor, { customColor = it }, label = { Text(if (vi) "Màu tùy chọn #RRGGBB" else "Custom color #RRGGBB") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            val validColor = customColor.matches(Regex("#[0-9a-fA-F]{6}"))
            OutlinedButton(enabled = validColor, onClick = { Floating.save(context, style.copy(color = customColor)) }) {
                Text(if (vi) "Áp dụng màu" else "Apply color")
            }
            Text(if (vi) "Xem trước lyric nổi" else "Floating lyric preview",
                color = Color(android.graphics.Color.parseColor(style.color)), fontSize = size.sp,
                modifier = Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 1f - transparency / 100f)).padding(12.dp))
        }
    }
}
