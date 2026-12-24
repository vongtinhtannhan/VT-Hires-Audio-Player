package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class WaveformTest {
    @Test fun loudAndQuietPartsKeepTheirPlaceInTheSong() {
        val wave = WaveformBuilder(durationUs = 1_000, bars = 4)
        listOf(0L to .1, 250L to .5, 500L to 1.0, 750L to .25).forEach { (time, level) -> wave.add(time, level * level * 10, 10) }
        val bars = requireNotNull(wave.build())
        assertEquals(1f, bars[2], .01f)
        assertTrue(bars[0] < bars[3] && bars[3] < bars[1] && bars[1] < bars[2])
    }

    @Test fun missingPartsAreFilledFromTheirNeighbours() {
        val wave = WaveformBuilder(1_000, 4)
        wave.add(0, 10.0, 10)
        wave.add(750, 10.0, 10)
        assertArrayEquals(floatArrayOf(1f, 1f, 1f, 1f), wave.build(), .01f)
    }

    @Test fun nothingDecodedMeansNoWaveform() {
        assertNull(WaveformBuilder(1_000, 4).build())
        assertNull("one bar out of a hundred says nothing about the song", WaveformBuilder(1_000, 100).apply { add(0, 1.0, 1) }.build())
    }

    @Test fun samplesPastTheEndCountForTheLastBar() {
        val wave = WaveformBuilder(1_000, 2)
        wave.add(0, 1.0, 10); wave.add(5_000, 10.0, 10)
        assertEquals(1f, requireNotNull(wave.build())[1], .01f)
    }

    @Test fun everyPcmEncodingGivesTheSameLevel() {
        fun buffer(size: Int, fill: ByteBuffer.() -> Unit) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).apply { flip() }
        val half16 = buffer(8) { repeat(4) { putShort((if (it % 2 == 0) 16_384 else -16_384).toShort()) } }
        val half24 = buffer(12) { repeat(4) { val v = if (it % 2 == 0) 0x400000 else -0x400000; put(v.toByte()); put((v shr 8).toByte()); put((v shr 16).toByte()) } }
        val half32 = buffer(16) { repeat(4) { putInt(if (it % 2 == 0) 0x40000000 else -0x40000000) } }
        val halfFloat = buffer(16) { repeat(4) { putFloat(if (it % 2 == 0) .5f else -.5f) } }
        val half8 = buffer(4) { repeat(4) { put((if (it % 2 == 0) 192 else 64).toByte()) } }
        listOf(half16 to PCM_16, half24 to PCM_24, half32 to PCM_32, halfFloat to PCM_FLOAT, half8 to PCM_8).forEach { (pcm, encoding) ->
            val energy = pcmEnergy(pcm, encoding)
            assertEquals("encoding $encoding", 4, energy.samples)
            assertEquals("encoding $encoding", 1.0, energy.sumOfSquares, .01)
        }
    }

    @Test fun storedWaveformReadsBackAndRejectsDamage() {
        val bars = FloatArray(WAVEFORM_BARS) { it / (WAVEFORM_BARS - 1f) }
        val bytes = encodeWaveform(bars)
        assertArrayEquals(bars, decodeWaveform(bytes), .01f)
        assertNull(decodeWaveform(bytes.copyOf(5)))
        assertNull(decodeWaveform(ByteArray(0)))
    }

    @Test fun longSongsAreSampledAndShortOnesReadInFull() {
        assertNull(waveformSamplePerBarUs(durationUs = 5 * 60_000_000L))
        val perBar = requireNotNull(waveformSamplePerBarUs(durationUs = 2 * 3_600_000_000L))
        assertTrue(perBar * WAVEFORM_BARS <= 10 * 60_000_000L)
    }
}
