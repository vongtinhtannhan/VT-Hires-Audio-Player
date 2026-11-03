package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Repack float-decoded integer PCM only when every sample is exactly representable. No rounding. */
internal object LosslessPcmPacking {
    fun floatToInteger(source: ByteBuffer, sourceBytes: Int, targetBits: Int): ByteBuffer {
        require(targetBits == 24 || targetBits == 32)
        require(sourceBytes >= 0 && sourceBytes % 4 == 0 && sourceBytes <= source.remaining())
        val input = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val output = ByteBuffer.allocateDirect(sourceBytes / 4 * (targetBits / 8)).order(ByteOrder.LITTLE_ENDIAN)
        val scale = if (targetBits == 24) 8_388_608.0 else 2_147_483_648.0
        repeat(sourceBytes / 4) {
            val sample = input.float
            val scaled = sample.toDouble() * scale
            require(sample.isFinite() && scaled >= -scale && scaled < scale && scaled == scaled.toLong().toDouble()) {
                "PCM float không biểu diễn chính xác bằng integer $targetBits-bit; Strict không làm tròn"
            }
            val integer = scaled.toLong().toInt()
            output.put(integer.toByte())
            output.put((integer shr 8).toByte())
            output.put((integer shr 16).toByte())
            if (targetBits == 32) output.put((integer shr 24).toByte())
        }
        output.flip()
        return output
    }
}
