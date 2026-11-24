package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One peaking filter: boost or cut [gainDb] around [frequencyHz]; a larger [q] is a narrower band. */
data class EqBand(val frequencyHz: Float, val gainDb: Float, val q: Float = 1.41f)

/** [enabled] false means the processor is inactive and the signal path is untouched. */
data class EqSettings(val enabled: Boolean, val bands: List<EqBand>) {
    /**
     * Headroom: the preamp cuts by the largest boost so a boosted band cannot push a full-scale
     * signal past 0 dBFS (overlapping bands can still add up a little; output is clamped).
     */
    val preampDb: Float get() = -(bands.maxOfOrNull { it.gainDb }?.coerceAtLeast(0f) ?: 0f)
}

/** Normalised biquad coefficients (a0 = 1). */
class BiquadCoefficients(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
    /** Filter gain in dB at [frequencyHz] for [sampleRate]; used by tests and the UI curve. */
    fun magnitudeDb(frequencyHz: Double, sampleRate: Double): Double {
        val w = 2.0 * PI * frequencyHz / sampleRate
        val cos1 = cos(w); val sin1 = sin(w); val cos2 = cos(2 * w); val sin2 = sin(2 * w)
        val numRe = b0 + b1 * cos1 + b2 * cos2
        val numIm = -(b1 * sin1 + b2 * sin2)
        val denRe = 1.0 + a1 * cos1 + a2 * cos2
        val denIm = -(a1 * sin1 + a2 * sin2)
        return 10.0 * log10((numRe * numRe + numIm * numIm) / (denRe * denRe + denIm * denIm))
    }

    companion object {
        /** RBJ audio-EQ-cookbook peaking filter. */
        fun peaking(frequencyHz: Double, gainDb: Double, q: Double, sampleRate: Double): BiquadCoefficients {
            val a = 10.0.pow(gainDb / 40.0)
            val w0 = 2.0 * PI * frequencyHz / sampleRate
            val alpha = sin(w0) / (2.0 * q)
            val cosW = cos(w0)
            val a0 = 1.0 + alpha / a
            return BiquadCoefficients(
                b0 = (1.0 + alpha * a) / a0, b1 = -2.0 * cosW / a0, b2 = (1.0 - alpha * a) / a0,
                a1 = -2.0 * cosW / a0, a2 = (1.0 - alpha / a) / a0,
            )
        }
    }
}

/**
 * Cascade of peaking filters over interleaved float samples. Bands that do nothing (under 0.05 dB)
 * or sit too close to Nyquist to be stable are skipped. Not thread-safe: one instance per stream.
 */
class ParametricEq(private val sampleRate: Int, private val channels: Int, settings: EqSettings) {
    private val filters: List<BiquadCoefficients> = settings.bands
        .filter { kotlin.math.abs(it.gainDb) >= MIN_GAIN_DB && it.frequencyHz > 10f && it.frequencyHz < sampleRate * MAX_FRACTION_OF_RATE && it.q > 0f }
        .map { BiquadCoefficients.peaking(it.frequencyHz.toDouble(), it.gainDb.toDouble().coerceIn(-24.0, 24.0), it.q.toDouble(), sampleRate.toDouble()) }
    private val z1 = Array(filters.size) { DoubleArray(channels) }
    private val z2 = Array(filters.size) { DoubleArray(channels) }
    private val preamp = 10.0.pow(settings.preampDb / 20.0)

    /** True when the settings change nothing, so callers may copy samples unchanged. */
    val isFlat: Boolean get() = filters.isEmpty()

    /** Filters [frames] frames of interleaved [samples] in place, clamping the result to +-1.0. */
    fun process(samples: FloatArray, frames: Int) {
        if (filters.isEmpty()) return
        for (frame in 0 until frames) {
            val base = frame * channels
            for (channel in 0 until channels) {
                var x = samples[base + channel] * preamp
                for (band in filters.indices) {
                    val f = filters[band]
                    val y = f.b0 * x + z1[band][channel]
                    z1[band][channel] = f.b1 * x - f.a1 * y + z2[band][channel]
                    z2[band][channel] = f.b2 * x - f.a2 * y
                    x = y
                }
                samples[base + channel] = x.coerceIn(-1.0, 1.0).toFloat()
            }
        }
    }

    private companion object {
        const val MIN_GAIN_DB = 0.05f
        const val MAX_FRACTION_OF_RATE = 0.45f
    }
}

/** RMS of a signal in dB relative to full scale; used by tests. */
internal fun rmsDb(samples: FloatArray, from: Int = 0, to: Int = samples.size): Double {
    var sum = 0.0
    for (i in from until to) sum += samples[i].toDouble() * samples[i]
    return 20.0 * log10(sqrt(sum / (to - from)))
}
