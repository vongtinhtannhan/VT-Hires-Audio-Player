package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import androidx.media3.common.C

data class UsbAudioStatus(
    val connected: Boolean,
    val name: String,
    val sampleRates: IntArray,
    val channelCounts: IntArray,
    val encodings: IntArray,
    val enabled: Boolean,
) {
    val summary: String
        get() = if (!connected) "Không có USB DAC" else "$name · ${sampleRates.joinToString().ifBlank { "Android không công bố sample rate" }} Hz"
}

data class UsbFormatValidation(
    val summary: String,
    /** True only when Android/DAC capabilities explicitly reject the format. */
    val incompatible: Boolean,
)

/**
 * A conservative, user-facing interpretation of the information Android lets a
 * regular application observe.  In particular, this deliberately never calls
 * the stream bit-perfect: the system mixer and the DAC itself are opaque here.
 */
data class UsbPlaybackVerification(
    val title: String,
    val detail: String,
)

/** A profile that has actually run through the native AAudio callback without underruns. */
data class AAudioVerifiedProfile(
    val deviceId: Int,
    val deviceName: String,
    val sampleRate: Int,
    val channelCount: Int,
)

object UsbAudioPolicy {
    const val PREFS = "player_prefs"
    const val KEY_HIFI = "usb_hifi_enabled"
    const val KEY_FORMAT_STATUS = "usb_hifi_format_status"
    const val KEY_STRICT = "usb_hifi_strict"
    const val KEY_ROUTE_STATUS = "usb_hifi_route_status"
    const val KEY_RENDER_STATUS = "usb_hifi_render_status"
    const val KEY_DIRECT_STATUS = "usb_hifi_direct_status"
    const val KEY_AAUDIO_STATUS = "usb_hifi_aaudio_status"
    const val KEY_AAUDIO_PROBE_STATUS = "usb_hifi_aaudio_probe_status"
    const val KEY_AAUDIO_PLAYBACK_STATUS = "usb_hifi_aaudio_playback_status"
    const val KEY_AAUDIO_VERIFIED_PROFILES = "usb_hifi_aaudio_verified_profiles"
    /** New callback-queue implementation. Off by default until explicit beta testing. */
    const val KEY_AAUDIO_QUEUE_BETA = "usb_hifi_aaudio_queue_beta"
    /** Legacy direct-ByteBuffer experiment. This must remain permanently disabled. */
    const val KEY_AAUDIO_PLAYBACK = "usb_hifi_aaudio_playback"

    fun status(context: Context): UsbAudioStatus {
        val device = selectedUsbDevice(context)
        return UsbAudioStatus(
            connected = device != null,
            name = device?.productName?.toString()?.ifBlank { "USB DAC" } ?: "USB DAC",
            sampleRates = device?.sampleRates ?: intArrayOf(),
            channelCounts = device?.channelCounts ?: intArrayOf(),
            encodings = device?.encodings ?: intArrayOf(),
            enabled = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HIFI, false),
        )
    }

    fun selectedUsbDevice(context: Context): AudioDeviceInfo? {
        val manager = context.getSystemService(AudioManager::class.java)
        return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull(::isUsbOutput)
    }

    private fun isUsbOutput(device: AudioDeviceInfo): Boolean =
        device.type == AudioDeviceInfo.TYPE_USB_DEVICE || device.type == AudioDeviceInfo.TYPE_USB_HEADSET

    /** Publishes the device selected by the *live* AAudio stream, not AudioTrack. */
    fun publishAaudioCallbackRoute(context: Context, playbackStatus: String) {
        if (!playbackStatus.startsWith("AAudio PCM beta callback queue")) {
            if (playbackStatus.contains("fallback") || playbackStatus.contains("lỗi") || playbackStatus.contains("đã phát hết")) clearLiveState(context)
            return
        }
        val streamDeviceId = Regex("device (\\d+)").find(playbackStatus)?.groupValues?.getOrNull(1)?.toIntOrNull()
        val manager = context.getSystemService(AudioManager::class.java)
        val device = streamDeviceId?.takeIf { it > 0 }?.let { id ->
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }
        }
        val route = when {
            device == null -> "AAudio callback đang phát; Android chưa công bố tên route"
            isUsbOutput(device) -> "AAudio callback route USB DAC: ${device.productName} (device ${device.id})"
            else -> "AAudio callback route: ${device.productName} (device ${device.id}, không phải USB DAC)"
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_ROUTE_STATUS, "") != route) prefs.edit().putString(KEY_ROUTE_STATUS, route).apply()
        publishPcmState(context, hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmState(
            verdict = hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmVerdict.COMPATIBLE,
            message = "$playbackStatus · bit-perfect chưa xác minh",
            deviceId = device?.id ?: 0,
        ))
    }

    fun verifiedAaudioProfiles(context: Context): List<AAudioVerifiedProfile> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_AAUDIO_VERIFIED_PROFILES, emptySet())
            .orEmpty()
            .mapNotNull { value ->
                val parts = value.split('\u001F')
                val deviceId = parts.getOrNull(0)?.toIntOrNull()
                val rate = parts.getOrNull(2)?.toIntOrNull()
                val channels = parts.getOrNull(3)?.toIntOrNull()
                if (parts.size == 4 && deviceId != null && rate != null && channels != null) AAudioVerifiedProfile(deviceId, parts[1], rate, channels) else null
            }
            .sortedWith(compareBy<AAudioVerifiedProfile> { it.deviceName }.thenBy { it.sampleRate }.thenBy { it.channelCount })

    fun encodingLabel(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM float"
        AudioFormat.ENCODING_AC3 -> "AC-3"
        AudioFormat.ENCODING_E_AC3 -> "E-AC-3"
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) when (encoding) {
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit"
            AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
            else -> "Encoding $encoding"
        } else "Encoding $encoding"
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun pcmEncodingLabel(encoding: Int): String = when (encoding) {
        C.ENCODING_PCM_8BIT -> "PCM 8-bit"
        C.ENCODING_PCM_16BIT -> "PCM 16-bit"
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> "PCM 24-bit"
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> "PCM 32-bit"
        C.ENCODING_PCM_FLOAT -> "PCM float"
        else -> "encoding $encoding"
    }

    /** Checks Android's direct PCM capability. This does not enable the direct sink by itself. */
    fun checkDirectPcmSupport(context: Context, sampleRate: Int?, channels: Int?, bitDepth: Int?): String {
        val result = when {
            !status(context).enabled || !status(context).connected -> "Direct PCM: cần bật USB Hi-Fi và kết nối DAC"
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> "Direct PCM: Android phiên bản này không hỗ trợ kiểm tra"
            sampleRate == null || sampleRate <= 0 -> "Direct PCM: thiếu sample rate của bài"
            channels != 1 && channels != 2 -> "Direct PCM: chỉ kiểm tra mono/stereo"
            else -> {
                val encoding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) when {
                    (bitDepth ?: 16) >= 32 -> AudioFormat.ENCODING_PCM_32BIT
                    (bitDepth ?: 16) > 16 -> AudioFormat.ENCODING_PCM_24BIT_PACKED
                    else -> AudioFormat.ENCODING_PCM_16BIT
                } else AudioFormat.ENCODING_PCM_16BIT
                val format = AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO)
                    .setEncoding(encoding)
                    .build()
                val attributes = android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                // API 33+: static AudioManager.getDirectPlaybackSupport() thay cho
                // AudioTrack.isDirectPlaybackSupported() đã deprecated.
                val directSupported = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    android.media.AudioManager.getDirectPlaybackSupport(format, attributes) !=
                        android.media.AudioManager.DIRECT_PLAYBACK_NOT_SUPPORTED
                } else {
                    @Suppress("DEPRECATION")
                    AudioTrack.isDirectPlaybackSupported(format, attributes)
                }
                if (directSupported) {
                    "Direct PCM: Android báo hỗ trợ ${sampleRate} Hz · ${encodingLabel(encoding)}"
                } else {
                    "Direct PCM: Android không báo hỗ trợ format này; đang dùng mixer chuẩn"
                }
            }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_DIRECT_STATUS, result).apply()
        return result
    }

    fun validateTrack(context: Context, sampleRate: Int?, channels: Int?): UsbFormatValidation {
        val validation = validateFormat(status(context), sampleRate, channels)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_FORMAT_STATUS, validation.summary).apply()
        return validation
    }

    /** Pure validation so Strict mode stays deterministic and unit-testable. */
    fun validateFormat(status: UsbAudioStatus, sampleRate: Int?, channels: Int?): UsbFormatValidation {
        return when {
            !status.enabled -> UsbFormatValidation("USB Hi-Fi tắt", false)
            !status.connected -> UsbFormatValidation("Chưa kết nối USB DAC", false)
            sampleRate == null || sampleRate <= 0 -> UsbFormatValidation("Không có sample rate để xác minh", false)
            status.sampleRates.isEmpty() -> UsbFormatValidation("DAC không công bố sample rate; không xác minh được", false)
            sampleRate !in status.sampleRates -> UsbFormatValidation(
                "Có thể resample: file ${sampleRate} Hz, DAC hỗ trợ ${status.sampleRates.joinToString()} Hz",
                true,
            )
            channels != null && channels > 0 && status.channelCounts.isNotEmpty() && channels !in status.channelCounts -> UsbFormatValidation(
                "Có thể trộn kênh: file $channels ch, DAC hỗ trợ ${status.channelCounts.joinToString()} ch",
                true,
            )
            else -> UsbFormatValidation(
                "Format compatible: ${sampleRate} Hz${channels?.takeIf { it > 0 }?.let { " · $it ch" }.orEmpty()} · bit depth chưa xác minh bởi Android",
                false,
            )
        }
    }

    /**
     * This confirms Android's effective output route for this process. It does
     * not claim that the DAC receives an untouched PCM bitstream.
     */
    @Volatile private var livePcmState: hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmState? = null

    fun clearLiveState(context: Context, preserveBlocked: Boolean = false) {
        if (preserveBlocked && livePcmState?.verdict == hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmVerdict.BLOCKED) return
        livePcmState = null
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ROUTE_STATUS, "Chờ route của stream đang phát")
            .putString(KEY_RENDER_STATUS, "Chưa có PCM của phiên phát hiện tại")
            .putString(KEY_FORMAT_STATUS, "Chưa xác minh phiên phát hiện tại")
            .remove(KEY_AAUDIO_VERIFIED_PROFILES).apply()
    }

    fun publishPcmState(context: Context, state: hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmState) {
        livePcmState = state
        val route = routeForLiveState(context, state)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ROUTE_STATUS, route)
            .putString(KEY_RENDER_STATUS, state.message + if (state.sampleRate > 0) " · ${state.sampleRate} Hz · ${state.channels} ch · ${pcmEncodingLabel(state.encoding)}" else "")
            .putString(KEY_FORMAT_STATUS, state.message).apply()
    }

    private fun routeForLiveState(context: Context, state: hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmState?): String {
        val manager = context.getSystemService(AudioManager::class.java)
        val actual = state?.deviceId?.takeIf { it > 0 }?.let { id -> manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id } }
        return when {
            actual == null -> "Chờ route của stream đang phát"
            isUsbOutput(actual) -> "Đang route USB DAC: ${actual.productName} (device ${actual.id})"
            else -> "Route hệ thống hiện tại: ${actual.productName} (không phải USB DAC)"
        }
    }

    fun refreshRouteStatus(context: Context): String {
        val configured = status(context)
        val result = when {
            !configured.enabled -> "USB Hi-Fi tắt"
            !configured.connected -> "Chưa kết nối USB DAC"
            else -> routeForLiveState(context, livePcmState)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ROUTE_STATUS, result).apply()
        return result
    }

    fun playbackVerification(context: Context): UsbPlaybackVerification {
        val status = status(context)
        val state = livePcmState
        if (status.enabled && state?.verdict == hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmVerdict.BLOCKED) {
            return UsbPlaybackVerification("USB Hi-Fi Strict đã chặn phát", state.message)
        }
        if (status.enabled && status.connected && state?.verdict == hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmVerdict.SYSTEM_BIT_PERFECT &&
            routeForLiveState(context, state).startsWith("Đang route USB DAC")) {
            return UsbPlaybackVerification("Hệ thống cấp USB BIT_PERFECT", state.message)
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return playbackVerification(
            status = status,
            routeStatus = prefs.getString(KEY_ROUTE_STATUS, "").orEmpty(),
            renderedStatus = prefs.getString(KEY_RENDER_STATUS, "").orEmpty(),
        )
    }

    /** Pure version used by UI and tests; do not infer a hardware bit-perfect claim here. */
    fun playbackVerification(
        status: UsbAudioStatus,
        routeStatus: String,
        renderedStatus: String,
    ): UsbPlaybackVerification {
        if (!status.enabled) return UsbPlaybackVerification(
            title = "USB Hi-Fi đang tắt",
            detail = "Bật Ưu tiên USB DAC để ứng dụng yêu cầu Android xuất qua DAC.",
        )
        if (!status.connected) return UsbPlaybackVerification(
            title = "Chưa kết nối USB DAC/AMP",
            detail = "Kết nối DAC rồi phát nhạc để xác minh đường xuất.",
        )
        return when {
            routeStatus.startsWith("Đang route USB DAC") && renderedStatus.contains("khớp sample rate nguồn") ->
                UsbPlaybackVerification(
                    title = "USB DAC đã route · sample rate AudioTrack khớp nguồn",
                    detail = "Đã xác minh route và định dạng ứng dụng đưa vào AudioTrack. Android/DAC vẫn không cho ứng dụng xác nhận bit-perfect phần cứng.",
                )
            routeStatus.startsWith("Đang route USB DAC") && renderedStatus.isNotBlank() ->
                UsbPlaybackVerification(
                    title = "USB DAC đã route · cần kiểm tra định dạng PCM",
                    detail = "${renderedStatus.substringAfter("AudioTrack: ", renderedStatus)}. Nếu khác nguồn, Android đang chuyển đổi định dạng.",
                )
            routeStatus.startsWith("Route hệ thống hiện tại") -> UsbPlaybackVerification(
                title = "USB DAC chưa là đầu ra thực tế",
                detail = routeStatus,
            )
            else -> UsbPlaybackVerification(
                title = "Chờ phát nhạc để xác minh USB DAC",
                detail = "Bắt đầu phát một bài, rồi cập nhật trạng thái đầu ra.",
            )
        }
    }
}


