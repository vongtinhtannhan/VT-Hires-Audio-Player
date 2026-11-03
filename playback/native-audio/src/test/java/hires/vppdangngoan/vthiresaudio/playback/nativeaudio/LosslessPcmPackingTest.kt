package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class LosslessPcmPackingTest {
    @Test fun strictClockDoesNotCountFramesTwiceAfterADiscontinuity() {
        assertEquals(1_000L, rebasedStartUs(1_000L, 0, 48_000))
        // 48,000 frames already submitted, next buffer stamped 1 s later than the stream start.
        val base = rebasedStartUs(1_000_000L, 48_000, 48_000)
        assertEquals(1_000_000L, base + 48_000 * 1_000_000L / 48_000)
    }

    private fun floats(vararg values: Float): ByteBuffer = ByteBuffer.allocate(values.size * 4)
        .order(ByteOrder.LITTLE_ENDIAN).apply { values.forEach { putFloat(it) }; flip() }

    @Test fun preservesLowBitsSignsAndFull24BitRangeWithoutAdvancingSource() {
        val values = intArrayOf(-8_388_608, -1, 0, 1, 8_388_607)
        val input = floats(*values.map { it / 8_388_608f }.toFloatArray())
        val output = LosslessPcmPacking.floatToInteger(input, input.remaining(), 24)
        assertEquals(0, input.position())
        for (expected in values) {
            val actual = (output.get().toInt() and 0xff) or ((output.get().toInt() and 0xff) shl 8) or (output.get().toInt() shl 16)
            assertEquals(expected, actual)
        }
    }
    @Test fun packs24BitDecodedFloatInto32BitContainerExactly() {
        val input = floats(-1f, -1f / 8_388_608, 0f, 1f / 8_388_608, 8_388_607f / 8_388_608)
        val output = LosslessPcmPacking.floatToInteger(input, input.remaining(), 32)
        assertArrayEquals(intArrayOf(Int.MIN_VALUE, -256, 0, 256, 0x7fffff00), IntArray(5) { output.int })
    }
    @Test fun rejectsSamplesThatWouldRequireRoundingOrClipping() {
        for (value in floatArrayOf(1f, Float.NaN, Float.POSITIVE_INFINITY, 1f / 16_777_216)) {
            try { LosslessPcmPacking.floatToInteger(floats(value), 4, 24); fail("Unrepresentable sample accepted: $value") }
            catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun honorsSourcePositionAndChunkBoundary() {
        val input = floats(.5f, 1f / 8_388_608, -.5f).apply { position(4) }
        val output = LosslessPcmPacking.floatToInteger(input, 4, 24)
        assertArrayEquals(byteArrayOf(1, 0, 0), ByteArray(output.remaining()).also { output.get(it) })
        assertEquals(4, input.position())
    }
}
