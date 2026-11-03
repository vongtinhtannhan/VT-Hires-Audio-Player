package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import android.media.AudioDeviceInfo
import android.os.Build

/**
 * Opens an AAudio output stream briefly in EXCLUSIVE mode, records what Android
 * actually grants, then closes it. It never receives or emits music samples.
 */
data class AAudioExclusiveProbeResult(
    val attempted: Boolean,
    val exclusiveGranted: Boolean,
    val sampleRate: Int = 0,
    val channelCount: Int = 0,
    val format: String = "",
    val message: String,
) {
    val summary: String
        get() = when {
            !attempted -> message
            exclusiveGranted -> "AAudio Exclusive đã được Android cấp: $sampleRate Hz · $channelCount ch · $format"
            else -> "AAudio Exclusive không được cấp: $message"
        }
}

object AAudioExclusiveProbe {
    fun probe(
        device: AudioDeviceInfo?,
        requestedSampleRate: Int?,
        requestedChannels: Int?,
    ): AAudioExclusiveProbeResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return AAudioExclusiveProbeResult(false, false, message = "AAudio yêu cầu Android 8.0 trở lên")
        }
        if (device == null) return AAudioExclusiveProbeResult(false, false, message = "Chưa kết nối USB DAC")
        if (device.type != AudioDeviceInfo.TYPE_USB_DEVICE && device.type != AudioDeviceInfo.TYPE_USB_HEADSET) {
            return AAudioExclusiveProbeResult(false, false, message = "Thiết bị hiện tại không phải USB DAC")
        }
        return parse(NativeBridge.probe(device.id, requestedSampleRate ?: 0, requestedChannels ?: 0))
    }

    /** Runs a short silent native stream test. Music playback must be stopped first. */
    fun stabilityCheck(
        device: AudioDeviceInfo?,
        requestedSampleRate: Int?,
        requestedChannels: Int?,
        durationMs: Int = 10_000,
    ): AAudioExclusiveProbeResult {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return AAudioExclusiveProbeResult(false, false, message = "AAudio yêu cầu Android 8.0 trở lên")
        }
        if (device == null) return AAudioExclusiveProbeResult(false, false, message = "Chưa kết nối USB DAC")
        if (device.type != AudioDeviceInfo.TYPE_USB_DEVICE && device.type != AudioDeviceInfo.TYPE_USB_HEADSET) {
            return AAudioExclusiveProbeResult(false, false, message = "Thiết bị hiện tại không phải USB DAC")
        }
        return parse(NativeBridge.stabilityCheck(device.id, requestedSampleRate ?: 0, requestedChannels ?: 0, durationMs))
    }

    private fun parse(value: String): AAudioExclusiveProbeResult {
        val fields = value.split('|', limit = 6)
        if (fields.size < 6) return AAudioExclusiveProbeResult(false, false, message = "Kết quả AAudio không hợp lệ: $value")
        return AAudioExclusiveProbeResult(
            attempted = fields[0] == "1",
            exclusiveGranted = fields[1] == "1",
            sampleRate = fields[2].toIntOrNull() ?: 0,
            channelCount = fields[3].toIntOrNull() ?: 0,
            format = fields[4],
            message = fields[5],
        )
    }

    private object NativeBridge {
        init { System.loadLibrary("vthires_aaudio_probe") }
        external fun probe(deviceId: Int, requestedSampleRate: Int, requestedChannels: Int): String
        external fun stabilityCheck(deviceId: Int, requestedSampleRate: Int, requestedChannels: Int, durationMs: Int): String
    }
}
