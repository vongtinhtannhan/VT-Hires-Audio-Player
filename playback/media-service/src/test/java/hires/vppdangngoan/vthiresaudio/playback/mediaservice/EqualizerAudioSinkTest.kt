package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.audio.AudioSink
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.EqBand
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.EqSettings
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.EqualizerAudioSink
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.PcmEqualizer
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class EqualizerAudioSinkTest {
    private class Recorder(val answers: ArrayDeque<Boolean> = ArrayDeque()) {
        val formats = mutableListOf<Format>()
        val buffers = mutableListOf<ByteBuffer>()
        val floats = mutableListOf<FloatArray>()
        var flushes = 0
    }

    /** A recording AudioSink without listing its ~30 methods: everything unlisted returns a default. */
    private fun delegate(recorder: Recorder): AudioSink = Proxy.newProxyInstance(AudioSink::class.java.classLoader, arrayOf(AudioSink::class.java)) { _, method, args ->
        when (method.name) {
            "configure" -> { recorder.formats += args[0] as Format; null }
            "handleBuffer" -> {
                val buffer = args[0] as ByteBuffer
                recorder.buffers += buffer
                val view = buffer.duplicate().order(ByteOrder.nativeOrder())
                recorder.floats += FloatArray(view.remaining() / 4) { view.getFloat() }
                recorder.answers.removeFirstOrNull() ?: true
            }
            "flush" -> { recorder.flushes++; null }
            else -> when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                java.lang.Float.TYPE -> 0f
                else -> null
            }
        }
    } as AudioSink

    private fun pcm(encoding: Int, channels: Int = 2) = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setPcmEncoding(encoding).setChannelCount(channels).setSampleRate(48_000).build()

    private fun enabledEqualizer(vararg bands: EqBand) = PcmEqualizer().also { it.update(EqSettings(true, bands.toList())) }

    private fun shorts(vararg values: Int): ByteBuffer =
        ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { buffer -> values.forEach { buffer.putShort(it.toShort()) } }.also { it.flip() }

    @Test fun enabledEqualizerTurnsAnyPcmIntoFloatForTheSink() {
        val recorder = Recorder()
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer())
        sink.configure(pcm(C.ENCODING_PCM_16BIT), 0, null)
        assertEquals(C.ENCODING_PCM_FLOAT, recorder.formats.single().pcmEncoding)
        assertEquals(48_000, recorder.formats.single().sampleRate)
        assertEquals(2, recorder.formats.single().channelCount)
        assertTrue(sink.handleBuffer(shorts(16384, -16384, 32767, -32768), 0, 1))
        assertEquals(listOf(0.5f, -0.5f, 32767 / 32768f, -1f), recorder.floats.single().toList())
    }

    @Test fun highResolutionSourcesAreEqualizedToo() {
        // Media3 skips user audio processors for 24-bit and float output, which is why this is a sink wrapper.
        val recorder = Recorder()
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer())
        sink.configure(pcm(C.ENCODING_PCM_24BIT, channels = 1), 0, null)
        assertEquals(C.ENCODING_PCM_FLOAT, recorder.formats.single().pcmEncoding)
        val input = ByteBuffer.wrap(byteArrayOf(0x00, 0x00, 0x40, 0x00, 0x00, 0xC0.toByte())).also { it.limit(6) }
        assertTrue(sink.handleBuffer(input, 0, 1))
        assertEquals(listOf(0.5f, -0.5f), recorder.floats.single().toList())
        sink.configure(pcm(C.ENCODING_PCM_FLOAT, channels = 1), 0, null)
        val floats = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.25f).putFloat(-0.75f).also { it.flip() }
        assertTrue(sink.handleBuffer(floats, 0, 1))
        assertEquals(listOf(0.25f, -0.75f), recorder.floats.last().toList())
    }

    @Test fun theBandGainReallyChangesTheAudio() {
        val recorder = Recorder()
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer(EqBand(1000f, -6f)))
        sink.configure(pcm(C.ENCODING_PCM_16BIT, channels = 1), 0, null)
        val frames = 48_000
        val tone = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        repeat(frames) { tone.putShort((0.25 * 32767 * sin(2 * PI * 1000.0 * it / 48_000)).toInt().toShort()) }
        tone.flip()
        assertTrue(sink.handleBuffer(tone, 0, 1))
        val out = recorder.floats.single()
        fun rmsDb(from: Int, to: Int, value: (Int) -> Double): Double = 20 * log10(sqrt((from until to).sumOf { value(it) * value(it) } / (to - from)))
        val inputDb = rmsDb(frames / 2, frames) { 0.25 * sin(2 * PI * 1000.0 * it / 48_000) }
        val outputDb = rmsDb(frames / 2, frames) { out[it].toDouble() }
        assertEquals(inputDb - 6.0, outputDb, 0.3)
    }

    @Test fun whenTheEqualizerIsOffTheStreamIsPassedThroughUntouched() {
        val recorder = Recorder()
        val sink = EqualizerAudioSink(delegate(recorder), PcmEqualizer())
        val format = pcm(C.ENCODING_PCM_24BIT)
        sink.configure(format, 0, null)
        assertSame(format, recorder.formats.single())
        val input = shorts(1, 2, 3, 4)
        assertTrue(sink.handleBuffer(input, 0, 1))
        assertSame(input, recorder.buffers.single())
    }

    @Test fun compressedPassthroughAndUnsupportedEncodingsAreLeftAlone() {
        val recorder = Recorder()
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer())
        val ac3 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_AC3).setChannelCount(6).setSampleRate(48_000).build()
        sink.configure(ac3, 0, null)
        assertSame(ac3, recorder.formats.last())
        val eightBit = pcm(C.ENCODING_PCM_8BIT)
        sink.configure(eightBit, 0, null)
        assertSame(eightBit, recorder.formats.last())
    }

    @Test fun aPartiallyAcceptedBufferIsOfferedAgainWithoutConvertingTwice() {
        val recorder = Recorder(ArrayDeque(listOf(false, true)))
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer())
        sink.configure(pcm(C.ENCODING_PCM_16BIT), 0, null)
        val input = shorts(100, 200, 300, 400)
        assertFalse(sink.handleBuffer(input, 0, 1))
        assertEquals(0, input.remaining())
        assertTrue(sink.handleBuffer(input, 0, 1))
        assertSame(recorder.buffers[0], recorder.buffers[1])
        assertEquals(recorder.floats[0].toList(), recorder.floats[1].toList())
    }

    @Test fun flushDropsAnUnfinishedBufferSoOldAudioIsNeverReplayed() {
        val recorder = Recorder(ArrayDeque(listOf(false)))
        val sink = EqualizerAudioSink(delegate(recorder), enabledEqualizer())
        sink.configure(pcm(C.ENCODING_PCM_16BIT), 0, null)
        assertFalse(sink.handleBuffer(shorts(1000, 1000, 1000, 1000), 0, 1))
        sink.flush()
        assertEquals(1, recorder.flushes)
        assertTrue(sink.handleBuffer(shorts(-8192, -8192, -8192, -8192), 0, 1))
        assertEquals(listOf(-0.25f, -0.25f, -0.25f, -0.25f), recorder.floats.last().toList())
        assertNotSame(recorder.floats[0], recorder.floats[1])
    }

    @Test fun wantsMatrix() {
        val on = enabledEqualizer()
        assertTrue(on.wants(pcm(C.ENCODING_PCM_16BIT)))
        assertTrue(on.wants(pcm(C.ENCODING_PCM_32BIT, channels = 6)))
        assertFalse(on.wants(pcm(C.ENCODING_PCM_8BIT)))
        assertFalse(on.wants(pcm(C.ENCODING_PCM_16BIT, channels = 9)))
        assertFalse(PcmEqualizer().wants(pcm(C.ENCODING_PCM_16BIT)))
    }
}
