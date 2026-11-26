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
 * are skipped, bands too close to Nyquist to be stable are dropped. Not thread-safe: one instance per stream.
 *
 * [retune] changes gains while playing without clearing the filter memory, and the preamp moves to
 * its new value over about 10 ms, so dragging an equalizer slider does not click.
 */
class ParametricEq(private val sampleRate: Int, private val channels: Int, settings: EqSettings) {
    private var bands: List<EqBand> = emptyList()
    private var filters: Array<BiquadCoefficients?> = emptyArray()
    private var z1: Array<DoubleArray> = emptyArray()
    private var z2: Array<DoubleArray> = emptyArray()
    private var preamp = 1.0
    private var targetPreamp = 1.0
    private val rampFrames = (sampleRate / 100).coerceAtLeast(1)

    init {
        retune(settings)
        preamp = targetPreamp // the first buffer starts at the right level
    }

    /** True when the settings change nothing, so callers may copy samples unchanged. */
    val isFlat: Boolean get() = filters.all { it == null } && preamp == 1.0 && targetPreamp == 1.0

    /** Applies new gains; filter state is kept when the band layout (frequencies and Q) is unchanged. */
    fun retune(settings: EqSettings) {
        val usable = settings.bands.filter { it.frequencyHz > 10f && it.frequencyHz < sampleRate * MAX_FRACTION_OF_RATE && it.q > 0f }
        val sameLayout = usable.size == bands.size && usable.indices.all { usable[it].frequencyHz == bands[it].frequencyHz && usable[it].q == bands[it].q }
        if (!sameLayout) {
            z1 = Array(usable.size) { DoubleArray(channels) }
            z2 = Array(usable.size) { DoubleArray(channels) }
        }
        val next = Array(usable.size) { index ->
            val band = usable[index]
            if (kotlin.math.abs(band.gainDb) < MIN_GAIN_DB) null
            else BiquadCoefficients.peaking(band.frequencyHz.toDouble(), band.gainDb.toDouble().coerceIn(-24.0, 24.0), band.q.toDouble(), sampleRate.toDouble())
        }
        // A band that stops filtering forgets its memory, so it restarts cleanly when turned up again.
        next.indices.forEach { if (next[it] == null) { z1[it].fill(0.0); z2[it].fill(0.0) } }
        bands = usable
        filters = next
        // Headroom only for boosts that are actually applied (a dropped band near Nyquist adds none).
        val boost = usable.filterIndexed { index, _ -> next[index] != null }.maxOfOrNull { it.gainDb.coerceIn(-24f, 24f) }?.coerceAtLeast(0f) ?: 0f
        targetPreamp = 10.0.pow(-boost / 20.0)
    }

    /** Filters [frames] frames of interleaved [samples] in place, clamping the result to +-1.0. */
    fun process(samples: FloatArray, frames: Int) {
        if (isFlat) return
        val step = (targetPreamp - preamp) / rampFrames
        for (frame in 0 until frames) {
            if (preamp != targetPreamp) {
                preamp += step
                if ((step > 0 && preamp > targetPreamp) || (step < 0 && preamp < targetPreamp) || step == 0.0) preamp = targetPreamp
            }
            val base = frame * channels
            for (channel in 0 until channels) {
                var x = samples[base + channel] * preamp
                for (band in filters.indices) {
                    val f = filters[band] ?: continue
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
