package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.AAudioExclusiveProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AudioOutputScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val devices = remember { outputDevices(context) }
    val prefs = remember { context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE) }
    var hiFiEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false)) }
    var strictMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)) }
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    var usb by remember { androidx.compose.runtime.mutableStateOf(UsbAudioPolicy.status(context)) }
    var formatStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_FORMAT_STATUS, "Chưa có bài đang phát để kiểm tra").orEmpty()) }
    var routeStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "Chờ phát nhạc để xác minh route").orEmpty()) }
    var renderStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_RENDER_STATUS, "Chờ AudioTrack khởi tạo").orEmpty()) }
    var directStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_DIRECT_STATUS, "Chờ kiểm tra bài đang phát").orEmpty()) }
    var aaudioStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_AAUDIO_PROBE_STATUS, prefs.getString(UsbAudioPolicy.KEY_AAUDIO_STATUS, "Chưa chạy AAudio Exclusive Probe")).orEmpty()) }
    var aaudioPlaybackStatus by remember { androidx.compose.runtime.mutableStateOf(prefs.getString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, "Beta chưa được khởi động trong phiên playback này").orEmpty()) }
    var verifiedAaudioProfiles by remember { androidx.compose.runtime.mutableStateOf(UsbAudioPolicy.verifiedAaudioProfiles(context)) }
    var probingAaudio by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var stressTestingAaudio by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var aaudioQueueBeta by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(prefs.getBoolean(UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA, false)) }
    var refreshingRoute by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val aaudioCallbackHealthy = aaudioPlaybackStatus.startsWith("AAudio PCM beta callback queue") && aaudioPlaybackStatus.contains("underrun 0")
    val aaudioCallbackFailed = aaudioPlaybackStatus.contains("fallback", ignoreCase = true) || aaudioPlaybackStatus.contains("lỗi", ignoreCase = true)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    DisposableEffect(context, prefs, audioManager) {
        val preferencesListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == UsbAudioPolicy.KEY_FORMAT_STATUS || key == UsbAudioPolicy.KEY_ROUTE_STATUS || key == UsbAudioPolicy.KEY_RENDER_STATUS || key == UsbAudioPolicy.KEY_DIRECT_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_PROBE_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_VERIFIED_PROFILES || key == UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA || key == UsbAudioPolicy.KEY_HIFI) {
                // PlaybackService performs the potentially expensive route query.
                // The UI only renders its most recently published result.
                usb = UsbAudioPolicy.status(context)
                formatStatus = prefs.getString(UsbAudioPolicy.KEY_FORMAT_STATUS, "Chưa có bài đang phát để kiểm tra").orEmpty()
                routeStatus = prefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "Chờ phát nhạc để xác minh route").orEmpty()
                renderStatus = prefs.getString(UsbAudioPolicy.KEY_RENDER_STATUS, "Chờ AudioTrack khởi tạo").orEmpty()
                directStatus = prefs.getString(UsbAudioPolicy.KEY_DIRECT_STATUS, "Chờ kiểm tra bài đang phát").orEmpty()
                aaudioStatus = prefs.getString(UsbAudioPolicy.KEY_AAUDIO_PROBE_STATUS, prefs.getString(UsbAudioPolicy.KEY_AAUDIO_STATUS, "Chưa chạy AAudio Exclusive Probe")).orEmpty()
                aaudioPlaybackStatus = prefs.getString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, "Beta chưa được khởi động trong phiên playback này").orEmpty()
                verifiedAaudioProfiles = UsbAudioPolicy.verifiedAaudioProfiles(context)
                aaudioQueueBeta = prefs.getBoolean(UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA, false)
            }
        }
        val deviceCallback = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { usb = UsbAudioPolicy.status(context) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { usb = UsbAudioPolicy.status(context) }
        }
        prefs.registerOnSharedPreferenceChangeListener(preferencesListener)
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(preferencesListener)
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        }
    }
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Column {
            Text("HI-FI", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = MaterialTheme.colorScheme.primary)
            Text("Đầu ra âm thanh", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onBackground)
        }
        Card(shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("USB Hi-Fi", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(usb.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (usb.connected) {
                    Text("Kênh DAC: ${usb.channelCounts.joinToString().ifBlank { "Android không công bố" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("PCM/codec DAC: ${usb.encodings.joinToString { UsbAudioPolicy.encodingLabel(it) }.ifBlank { "Android không công bố" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val hiFiActive = usb.enabled && usb.connected
                val verification = UsbAudioPolicy.playbackVerification(context)
                val badgeColor = if (hiFiActive) HiFiGold else MaterialTheme.colorScheme.onSurfaceVariant
                Text(
                    if (verification.title == "Hệ thống cấp USB BIT_PERFECT") "Hệ thống cấp BIT_PERFECT · chưa đo tại DAC"
                    else if (hiFiActive) "USB Hi-Fi đang bật · Bit-perfect chưa xác minh" else "Bit-perfect chưa xác minh",
                    style = MaterialTheme.typography.labelMedium,
                    color = badgeColor,
                    modifier = Modifier.clip(CircleShape).background(badgeColor.copy(alpha = .14f)).border(1.dp, badgeColor.copy(alpha = .45f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                )
                Text(verification.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Text(verification.detail, style = MaterialTheme.typography.bodySmall)
                Text(formatStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(routeStatus, style = MaterialTheme.typography.bodySmall)
                Text(renderStatus, style = MaterialTheme.typography.bodySmall)
                Text(directStatus, style = MaterialTheme.typography.bodySmall)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled =  usb.enabled && usb.connected && !refreshingRoute,
                    onClick = {
                        refreshingRoute = true
                        scope.launch {
                            withContext(Dispatchers.Default) { UsbAudioPolicy.refreshRouteStatus(context) }
                            routeStatus = prefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "Chờ phát nhạc để xác minh route").orEmpty()
                            refreshingRoute = false
                        }
                    },
                ) { Text(if (refreshingRoute) "Đang cập nhật..." else "Cập nhật trạng thái đầu ra") }
                androidx.compose.material3.FilledTonalButton(onClick = { shareUsbDiagnosticReport(context) }, modifier = Modifier.fillMaxWidth()) { Text("Xuất báo cáo USB DAC") }
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled =  usb.connected && !probingAaudio,
                    onClick = {
                        probingAaudio = true
                        scope.launch {
                            val result = withContext(Dispatchers.Default) {
                                AAudioExclusiveProbe.probe(
                                    device = UsbAudioPolicy.selectedUsbDevice(context),
                                    requestedSampleRate = usb.sampleRates.firstOrNull(),
                                    requestedChannels = usb.channelCounts.firstOrNull(),
                                )
                            }
                            aaudioStatus = result.summary
                            prefs.edit().putString(UsbAudioPolicy.KEY_AAUDIO_PROBE_STATUS, result.summary).apply()
                            probingAaudio = false
                        }
                    },
                ) { Text(if (probingAaudio) "Đang kiểm tra AAudio..." else "Kiểm tra AAudio Exclusive (beta)") }
                Text("Chỉ mở rồi đóng stream kiểm tra; không phát nhạc, không khẳng định bit-perfect.", style = MaterialTheme.typography.bodySmall)
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled =  usb.connected && !probingAaudio && !stressTestingAaudio,
                    onClick = {
                        stressTestingAaudio = true
                        scope.launch {
                            val device = UsbAudioPolicy.selectedUsbDevice(context)
                            // Limit the full test so an unusually verbose Android device
                            // cannot keep the settings screen busy indefinitely. Q15 exposes
                            // four relevant rates: 44.1/48/88.2/96 kHz.
                            val rates = usb.sampleRates.distinct().take(4).ifEmpty { listOf(48_000) }
                            val channels = usb.channelCounts.firstOrNull { it == 2 } ?: usb.channelCounts.firstOrNull() ?: 2
                            val results = withContext(Dispatchers.Default) {
                                rates.map { rate -> AAudioExclusiveProbe.stabilityCheck(device, rate, channels) }
                            }
                            val passed = results.count { it.exclusiveGranted }
                            aaudioStatus = "AAudio kiểm tra đầy đủ: $passed/${results.size} profile đạt · " + results.joinToString(" | ") { "${it.sampleRate} Hz: ${it.message}" }
                            prefs.edit().putString(UsbAudioPolicy.KEY_AAUDIO_PROBE_STATUS, aaudioStatus).apply()
                            stressTestingAaudio = false
                        }
                    },
                ) { Text(if (stressTestingAaudio) "Đang kiểm tra AAudio..." else "Kiểm tra đầy đủ AAudio (40 giây)") }
                Text("Hãy tạm dừng nhạc trước khi chạy. Test phát im lặng 10 giây cho tối đa 4 sample rate; nếu rút DAC trong lúc chạy, kết quả sẽ báo lỗi profile tương ứng. Không thay đổi đường phát nhạc.", style = MaterialTheme.typography.bodySmall)
                Card(
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Kết quả kiểm tra AAudio", style = MaterialTheme.typography.titleSmall)
                        Text(
                            aaudioStatus.ifBlank { "Chưa chạy kiểm tra. Dừng nhạc, sau đó bấm Kiểm tra đầy đủ AAudio (40 giây)." },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (verifiedAaudioProfiles.isNotEmpty()) {
                    Card(
                        modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("Profile AAudio đã chạy ổn định", style = MaterialTheme.typography.titleSmall)
                            verifiedAaudioProfiles.groupBy { it.deviceName }.forEach { (deviceName, profiles) ->
                                val profileText = profiles.joinToString { profile ->
                                    "${formatSampleRate(profile.sampleRate)} · ${profile.channelCount} ch"
                                }
                                Text("$deviceName: $profileText", style = MaterialTheme.typography.bodySmall)
                            }
                            Text("Chỉ xác nhận callback PCM của ứng dụng đã chạy không underrun; không khẳng định bit-perfect phần cứng.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("AAudio PCM callback beta", modifier = Modifier.weight(1f))
                    Switch(
                        checked = aaudioQueueBeta,
                        enabled = usb.connected && usb.enabled && !stressTestingAaudio,
                        onCheckedChange = { enabled ->
                            aaudioQueueBeta = enabled
                            prefs.edit().putBoolean(UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA, enabled).apply()
                            aaudioPlaybackStatus = if (enabled) {
                                "AAudio PCM callback beta đã được bật cho lần khởi động playback tiếp theo. Dừng nhạc và mở lại ứng dụng trước khi thử."
                            } else {
                                "AAudio PCM callback beta đã tắt; Media3/AudioTrack là đường phát ổn định."
                            }
                            prefs.edit().putString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, aaudioPlaybackStatus).apply()
                        },
                    )
                }
                Text("Đây là nhánh thử nghiệm mới có hàng đợi PCM native và fallback Media3. Mặc định tắt; chỉ bật sau khi đã chạy kiểm tra AAudio đạt.", style = MaterialTheme.typography.bodySmall)
                Card(
                    modifier = Modifier.padding(top = 4.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            aaudioCallbackHealthy -> MaterialTheme.colorScheme.secondaryContainer
                            aaudioCallbackFailed -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.tertiaryContainer
                        },
                    ),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(if (aaudioCallbackHealthy) "AAudio PCM đang chạy ổn định" else "Trạng thái phát callback beta", style = MaterialTheme.typography.titleSmall)
                        Text(aaudioPlaybackStatus, style = MaterialTheme.typography.bodySmall)
                    }
                }
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ưu tiên USB DAC", modifier = Modifier.weight(1f))
                    Switch(hiFiEnabled, onCheckedChange = { enabled -> hiFiEnabled = enabled; prefs.edit().putBoolean(UsbAudioPolicy.KEY_HIFI, enabled).apply() })
                }
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("USB Hi-Fi Strict", modifier = Modifier.weight(1f))
                    Switch(strictMode, onCheckedChange = { enabled -> strictMode = enabled; prefs.edit().putBoolean(UsbAudioPolicy.KEY_STRICT, enabled).apply() }, enabled = hiFiEnabled)
                }
                if (strictMode) Text("Chỉ phát khi Android 14+ cấp BIT_PERFECT đúng định dạng PCM và decoder giữ độ phân giải nguồn. Thiếu thông tin, mất DAC hoặc bị thu hồi profile sẽ chặn phát, không fallback. Android cũ cần tắt Strict để phát ở chế độ tương thích.", style = MaterialTheme.typography.bodySmall)
                Text("Khi bật: Equalizer bị tắt để tránh thay đổi mẫu âm thanh.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("THIẾT BỊ ĐẦU RA", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
        devices.forEach { device ->
            val shape = RoundedCornerShape(18.dp)
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainerLow).border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), shape).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Box(Modifier.size(10.dp).clip(CircleShape).background(if (device.typeName == "USB DAC") HiFiGold else MaterialTheme.colorScheme.primary))
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(device.productName?.toString() ?: "Unknown", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(device.typeName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (devices.isEmpty()) Text("Android did not expose an output device", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val HiFiGold = Color(0xFFF5C451)

private data class OutputDevice(val productName: CharSequence?, val typeName: String)

private fun outputDevices(context: Context): List<OutputDevice> {
    val manager = context.getSystemService(AudioManager::class.java)
    return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { OutputDevice(it.productName, typeName(it.type)) }
}

private fun typeName(type: Int): String = when (type) {
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB DAC"
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth"
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Built-in speaker"
    else -> "Audio output"
}

private fun formatSampleRate(sampleRate: Int): String =
    if (sampleRate % 1_000 == 0) "${sampleRate / 1_000} kHz" else "${sampleRate / 1_000.0} kHz"

private fun shareUsbDiagnosticReport(context: Context) {
    val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
    val usb = UsbAudioPolicy.status(context)
    val profiles = UsbAudioPolicy.verifiedAaudioProfiles(context)
    val usbLogs = DiagnosticLog.read(context)
        .lineSequence()
        .filter { line -> line.contains("usb", ignoreCase = true) || line.contains("aaudio", ignoreCase = true) }
        .toList()
        .takeLast(40)
        .joinToString("\n")
    val report = buildString {
        appendLine("VT Hires Audio — USB DAC report")
        appendLine("DAC: ${if (usb.connected) usb.name else "not connected"}")
        appendLine("USB Hi-Fi: ${if (usb.enabled) "enabled" else "disabled"}")
        appendLine("Route: ${prefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "").orEmpty()}")
        appendLine("AAudio callback: ${prefs.getString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, "").orEmpty()}")
        appendLine("Format check: ${prefs.getString(UsbAudioPolicy.KEY_FORMAT_STATUS, "").orEmpty()}")
        appendLine("Profiles stable: ${profiles.joinToString { "${it.deviceName} ${formatSampleRate(it.sampleRate)} ${it.channelCount}ch" }}")
        appendLine("Recent USB/AAudio events:")
        appendLine(usbLogs.ifBlank { "No USB/AAudio events recorded" })
    }
    context.startActivity(
        Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, report)
            },
            "Chia sẻ báo cáo USB DAC",
        ),
    )
}
