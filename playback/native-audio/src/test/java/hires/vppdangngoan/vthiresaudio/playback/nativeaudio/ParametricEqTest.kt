package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParametricEqTest {
    private val rate = 48_000

    private fun sine(frequency: Double, amplitude: Double, seconds: Double = 1.0, channels: Int = 1): FloatArray {
        val frames = (rate * seconds).toInt()
        return FloatArray(frames * channels) { i -> (amplitude * sin(2 * PI * frequency * (i / channels) / rate)).toFloat() }
    }

    @Test fun peakingFilterHitsItsGainAtTheCentreAndLeavesFarBandsAlone() {
        val boost = BiquadCoefficients.peaking(1000.0, 6.0, 1.41, rate.toDouble())
        assertEquals(6.0, boost.magnitudeDb(1000.0, rate.toDouble()), 0.05)
        assertTrue(abs(boost.magnitudeDb(100.0, rate.toDouble())) < 0.5)
        assertTrue(abs(boost.magnitudeDb(10_000.0, rate.toDouble())) < 0.5)
        val cut = BiquadCoefficients.peaking(1000.0, -6.0, 1.41, rate.toDouble())
        assertEquals(-6.0, cut.magnitudeDb(1000.0, rate.toDouble()), 0.05)
    }

    @Test fun boostedSineRisesByTheBandGainAndPreampCancelsIt() {
        val settings = EqSettings(true, listOf(EqBand(1000f, 6f)))
        assertEquals(-6f, settings.preampDb, 0f)
        val input = sine(1000.0, 0.25)
        val output = input.copyOf()
        ParametricEq(rate, 1, settings).process(output, output.size)
        // Settled second half: +6 dB band and -6 dB preamp are level with the input.
        assertEquals(rmsDb(input, input.size / 2), rmsDb(output, output.size / 2), 0.2)
        val untouched = input.copyOf()
        ParametricEq(rate, 1, EqSettings(true, listOf(EqBand(1000f, 6f)))).process(untouched, untouched.size)
        // A tone far from the band is only cut by the preamp.
        val far = sine(100.0, 0.25)
        val farOut = far.copyOf()
        ParametricEq(rate, 1, settings).process(farOut, farOut.size)
        assertEquals(rmsDb(far, far.size / 2) - 6.0, rmsDb(farOut, farOut.size / 2), 0.7)
    }

    @Test fun flatSettingsLeaveSamplesUntouchedAndReportFlat() {
        val eq = ParametricEq(rate, 2, EqSettings(true, List(10) { EqBand(1000f * (it + 1), 0f) }))
        assertTrue(eq.isFlat)
        val input = sine(440.0, 0.5, 0.1, channels = 2)
        val output = input.copyOf()
        eq.process(output, output.size / 2)
        assertTrue(input.contentEquals(output))
    }

    @Test fun bandsNearNyquistAreSkippedInsteadOfGoingUnstable() {
        assertTrue(ParametricEq(22_050, 1, EqSettings(true, listOf(EqBand(20_000f, 12f)))).isFlat)
    }

    @Test fun overlappingBoostsAreClampedAtFullScale() {
        val eq = ParametricEq(rate, 1, EqSettings(true, listOf(EqBand(1000f, 12f), EqBand(1100f, 12f))))
        val signal = sine(1050.0, 1.0)
        eq.process(signal, signal.size)
        assertTrue(signal.all { abs(it) <= 1.0f })
        assertTrue(signal.any { abs(it) == 1.0f })
    }

    @Test fun channelsAreFilteredIndependently() {
        val frames = rate / 2
        val stereo = FloatArray(frames * 2) { i -> if (i % 2 == 0) (0.25 * sin(2 * PI * 1000.0 * (i / 2) / rate)).toFloat() else 0f }
        ParametricEq(rate, 2, EqSettings(true, listOf(EqBand(1000f, 6f)))).process(stereo, frames)
        assertTrue((0 until frames).all { stereo[it * 2 + 1] == 0f })
    }
}
