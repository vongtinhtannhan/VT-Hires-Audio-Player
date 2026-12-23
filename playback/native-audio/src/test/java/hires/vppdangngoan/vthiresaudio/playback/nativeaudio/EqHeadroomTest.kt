package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/** Neighbouring boosts add up, so the preamp must follow the peak of the whole chain. */
class EqHeadroomTest {
    private val centres = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    private fun bands(vararg gains: Float) = centres.mapIndexed { i, f -> EqBand(f, gains.getOrElse(i) { 0f }) }

    /** Highest level left after the preamp, checked on a grid ten times finer than the implementation's. */
    private fun peakAfterPreamp(bands: List<EqBand>, rate: Int): Double {
        val chain = bands.filter { it.gainDb != 0f && it.frequencyHz < rate * 0.45f }
            .map { BiquadCoefficients.peaking(it.frequencyHz.toDouble(), it.gainDb.toDouble(), it.q.toDouble(), rate.toDouble()) }
        val top = (0..2000).maxOf { i -> val f = 10.0 * (rate / 2 * 0.999 / 10.0).pow(i / 2000.0); chain.sumOf { it.magnitudeDb(f, rate.toDouble()) } }
        return top + eqPreampDb(bands, rate)
    }

    @Test fun nothingRisesAboveFullScale() {
        val cases = mapOf("bass" to bands(6f, 5f, 4f, 2f), "two" to bands(0f, 0f, 0f, 0f, 6f, 6f), "all" to bands(*FloatArray(10) { 12f }),
            "mixed" to bands(4f, -3f, 0f, 2f, 5f, 5f, -6f, 3f, 6f, 6f))
        for ((name, set) in cases) for (rate in listOf(44_100, 48_000, 192_000)) {
            val peak = peakAfterPreamp(set, rate)
            assertTrue("$name at $rate: $peak dB", peak <= 0.1)
            assertTrue("$name at $rate is cut too much: $peak dB", peak >= -0.1)
        }
    }

    @Test fun cutsAloneNeedNoHeadroomAndOneBoostNeedsItsOwnGain() {
        assertEquals(0f, eqPreampDb(bands(-6f, -3f), 48_000), 0f)
        assertEquals(-6f, eqPreampDb(listOf(EqBand(1000f, 6f)), 48_000), 0.05f)
    }

    @Test fun fullScaleToneAtThePeakNoLongerClips() {
        val rate = 48_000
        val eq = ParametricEq(rate, 1, EqSettings(true, listOf(EqBand(1000f, 12f), EqBand(1100f, 12f))))
        val signal = FloatArray(rate) { sin(2 * PI * 1050.0 * it / rate).toFloat() }
        eq.process(signal, signal.size)
        // Past the filter's start-up, the loudest sample is just at full scale instead of cut flat.
        val settled = signal.drop(rate / 2)
        assertTrue(settled.count { abs(it) >= 1f } < settled.size / 1000)
        assertTrue(settled.maxOf { abs(it) } > 0.97f)
    }
}
