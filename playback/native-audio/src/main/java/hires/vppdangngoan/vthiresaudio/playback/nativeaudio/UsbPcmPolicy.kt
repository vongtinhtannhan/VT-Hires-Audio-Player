package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi

enum class UsbPcmVerdict { UNKNOWN, COMPATIBLE, SYSTEM_BIT_PERFECT, BLOCKED }

/** A live sink observation. Never restored from preferences as playback authority. */
data class UsbPcmState(
    val verdict: UsbPcmVerdict = UsbPcmVerdict.UNKNOWN,
    val message: String,
    val deviceId: Int = 0,
    val sampleRate: Int = 0,
    val channels: Int = 0,
    val encoding: Int = 0,
)

@UnstableApi
internal object UsbPcmPolicy {
    @android.annotation.TargetApi(31)
    fun platformEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> android.media.AudioFormat.ENCODING_PCM_16BIT
        C.ENCODING_PCM_FLOAT -> android.media.AudioFormat.ENCODING_PCM_FLOAT
        C.ENCODING_PCM_24BIT -> android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED
        C.ENCODING_PCM_32BIT -> android.media.AudioFormat.ENCODING_PCM_32BIT
        else -> android.media.AudioFormat.ENCODING_INVALID
    }
    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
        else -> 0
    }

    fun sourceMismatch(source: Format?, decoded: Format): String? {
        if (source == null) return "Chưa có định dạng nguồn để xác minh"
        if (source.sampleRate <= 0 || source.channelCount <= 0) return "Thiếu sample rate/kênh của nguồn"
        if (source.sampleRate != decoded.sampleRate || source.channelCount != decoded.channelCount) {
            return "Decoder đã đổi sample rate hoặc số kênh của nguồn"
        }
        val sourceBits = sourceBits(source)
        if (sourceBits == 0) return "Chưa xác minh được bit depth nguồn; Strict không tự suy đoán PCM16"
        val decodedBits = if (decoded.pcmEncoding == C.ENCODING_PCM_FLOAT) 24 else bytesPerSample(decoded.pcmEncoding) * 8
        if (decodedBits < sourceBits) return "Decoder giảm độ phân giải: $sourceBits-bit → $decodedBits-bit"
        return null
    }

    fun sourceBits(source: Format): Int {
        val bits = bytesPerSample(source.pcmEncoding) * 8
        if (bits > 0) return if (source.pcmEncoding == C.ENCODING_PCM_FLOAT) 24 else bits
        // Media3 FLAC extractor passes fLaC + metadata header + STREAMINFO to the decoder.
        if (source.sampleMimeType == MimeTypes.AUDIO_FLAC) {
            val data = source.initializationData.firstOrNull() ?: return 0
            if (data.size >= 26 && data[0] == 'f'.code.toByte() && data[1] == 'L'.code.toByte() &&
                data[2] == 'a'.code.toByte() && data[3] == 'C'.code.toByte()) {
                return (((data[20].toInt() and 1) shl 4) or ((data[21].toInt() and 0xff) ushr 4)) + 1
            }
        }
        return 0
    }
}
