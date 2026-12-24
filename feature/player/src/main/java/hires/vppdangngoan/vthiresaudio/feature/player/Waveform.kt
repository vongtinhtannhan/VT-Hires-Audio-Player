package hires.vppdangngoan.vthiresaudio.feature.player

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

internal const val WAVEFORM_BARS = 100

// Values of AudioFormat.ENCODING_PCM_*; the 24 and 32 bit names only exist from Android 12.
internal const val PCM_16 = 2
internal const val PCM_8 = 3
internal const val PCM_FLOAT = 4
internal const val PCM_24 = 21
internal const val PCM_32 = 22

internal data class PcmEnergy(val sumOfSquares: Double, val samples: Int)

/** Energy of the decoded samples left in [pcm], with full scale at 1.0. */
internal fun pcmEnergy(pcm: ByteBuffer, encoding: Int): PcmEnergy {
    pcm.order(ByteOrder.LITTLE_ENDIAN)
    var sum = 0.0
    var samples = 0
    fun add(value: Float) { sum += value * value; samples++ }
    when (encoding) {
        PCM_8 -> while (pcm.hasRemaining()) add(((pcm.get().toInt() and 0xFF) - 128) / 128f)
        PCM_24 -> while (pcm.remaining() >= 3) {
            val low = pcm.get().toInt() and 0xFF
            val middle = pcm.get().toInt() and 0xFF
            add(((pcm.get().toInt() shl 16) or (middle shl 8) or low) / 8_388_608f)
        }
        PCM_32 -> while (pcm.remaining() >= 4) add(pcm.getInt() / 2_147_483_648f)
        PCM_FLOAT -> while (pcm.remaining() >= 4) add(pcm.getFloat())
        else -> while (pcm.remaining() >= 2) add(pcm.getShort() / 32_768f)
    }
    return PcmEnergy(sum, samples)
}

/** Collects loudness per bar while a song is decoded. */
internal class WaveformBuilder(private val durationUs: Long, private val bars: Int = WAVEFORM_BARS) {
    private val sums = DoubleArray(bars)
    private val counts = LongArray(bars)

    fun add(timeUs: Long, sumOfSquares: Double, samples: Int) {
        if (samples <= 0 || durationUs <= 0) return
        val bar = (timeUs.coerceAtLeast(0L) * bars / durationUs).coerceAtMost(bars - 1L).toInt()
        sums[bar] += sumOfSquares
        counts[bar] += samples.toLong()
    }

    /** Heights from 0 to 1, the loudest part being 1; null when too little of the song was decoded. */
    fun build(): FloatArray? {
        val known = counts.indices.filter { counts[it] > 0 }
        if (known.isEmpty() || known.size < bars / 2) return null
        val levels = FloatArray(bars) { index ->
            // A bar no buffer started in takes the level of the nearest one.
            val from = if (counts[index] > 0) index else known.minBy { kotlin.math.abs(it - index) }
            sqrt(sums[from] / counts[from]).toFloat()
        }
        val loudest = levels.max()
        return if (loudest <= 0f) levels else FloatArray(bars) { levels[it] / loudest }
    }
}

private const val FULL_DECODE_LIMIT_US = 15 * 60_000_000L
private const val SAMPLED_TOTAL_US = 5 * 60_000_000L

/** How much of each bar to decode, or null to decode everything: a two hour mix is only sampled. */
internal fun waveformSamplePerBarUs(durationUs: Long): Long? =
    if (durationUs <= FULL_DECODE_LIMIT_US) null else SAMPLED_TOTAL_US / WAVEFORM_BARS

private const val STORED_VERSION: Byte = 1

internal fun encodeWaveform(bars: FloatArray): ByteArray =
    ByteArray(bars.size + 1) { if (it == 0) STORED_VERSION else (bars[it - 1].coerceIn(0f, 1f) * 255).toInt().toByte() }

internal fun decodeWaveform(bytes: ByteArray): FloatArray? {
    if (bytes.size != WAVEFORM_BARS + 1 || bytes[0] != STORED_VERSION) return null
    return FloatArray(WAVEFORM_BARS) { (bytes[it + 1].toInt() and 0xFF) / 255f }
}
