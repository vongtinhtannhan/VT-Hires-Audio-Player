package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class ParametricEqRetuneTest {
    private val rate = 48_000

    private fun tone(frames: Int, from: Int) = FloatArray(frames) { (0.25 * sin(2 * PI * 1000.0 * (from + it) / rate)).toFloat() }

    /** Largest sample-to-sample step: a reset filter shows up as a jump far above the tone's own slope. */
    private fun maxStep(samples: FloatArray, previous: Float): Float {
        var last = previous; var max = 0f
        for (s in samples) { max = maxOf(max, abs(s - last)); last = s }
        return max
    }

    @Test fun retuningWhilePlayingDoesNotClick() {
        val eq = ParametricEq(rate, 1, EqSettings(true, listOf(EqBand(1000f, 6f))))
        val first = tone(4_800, 0)
        eq.process(first, first.size)
        val steady = maxStep(first.copyOfRange(2_400, 4_800), first[2_399])
        eq.retune(EqSettings(true, listOf(EqBand(1000f, 6.5f))))
        val next = tone(480, 4_800)
        eq.process(next, next.size)
        assertTrue("step ${maxStep(next, first.last())} vs steady $steady", maxStep(next, first.last()) < steady * 1.5f)
    }

    @Test fun droppedBandAddsNoHeadroomCut() {
        assertTrue(ParametricEq(22_050, 1, EqSettings(true, listOf(EqBand(20_000f, 12f)))).isFlat)
    }
}
