package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BitPerfectAudioSinkTest {
    private val pcm24 = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_RAW)
        .setSampleRate(96_000).setChannelCount(2).setPcmEncoding(C.ENCODING_PCM_24BIT).build()

    private class RecordingFallback : ForwardingAudioSink(DefaultAudioSink.Builder(RuntimeEnvironment.getApplication()).build()) {
        var configurations = 0
        var writes = 0
        override fun configure(format: Format, size: Int, channels: IntArray?) { configurations++ }
        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            writes++
            buffer.position(buffer.limit())
            return true
        }
    }

    @Test @Config(sdk = [29]) fun android10StrictBlocksBeforeFallbackReceivesAnything() {
        val fallback = RecordingFallback()
        val states = mutableListOf<UsbPcmState>()
        val sink = BitPerfectAudioSink(RuntimeEnvironment.getApplication(), fallback, { true }, { pcm24 }, states::add)
        try { sink.configure(pcm24, 0, null); fail("Unsupported Strict was accepted") }
        catch (expected: AudioSink.ConfigurationException) { assertTrue(expected.message!!.contains("Android 14")) }
        assertEquals(0, fallback.configurations)
        assertEquals(0, fallback.writes)
        assertEquals(UsbPcmVerdict.BLOCKED, states.last().verdict)
    }

    @Test fun decoderPrecisionLossIsBlockedBeforeWritingFirstByte() {
        val fallback = RecordingFallback()
        val states = mutableListOf<UsbPcmState>()
        val sink = BitPerfectAudioSink(RuntimeEnvironment.getApplication(), fallback, { true }, { pcm24 }, states::add)
        sink.configure(pcm24.buildUpon().setPcmEncoding(C.ENCODING_PCM_16BIT).build(), 0, null)
        val buffer = ByteBuffer.wrap(byteArrayOf(1, 2, 3, 4))
        try { sink.handleBuffer(buffer, 0, 1); fail("Decoder truncation was accepted") }
        catch (_: AudioSink.WriteException) { }
        assertEquals(0, buffer.position())
        assertEquals(0, fallback.writes)
        assertTrue(states.last().message.contains("24-bit → 16-bit"))
    }

    @Test fun seekFlushDoesNotBypassStrictOrConsumeDataWithoutDac() {
        val fallback = RecordingFallback()
        val sink = BitPerfectAudioSink(RuntimeEnvironment.getApplication(), fallback, { true }, { pcm24 }, {})
        sink.configure(pcm24, 0, null)
        sink.flush()
        val buffer = ByteBuffer.wrap(ByteArray(6) { (it + 1).toByte() })
        try { sink.handleBuffer(buffer, 0, 1); fail("Missing USB device was accepted") }
        catch (_: AudioSink.WriteException) { }
        assertEquals(0, fallback.configurations)
        assertEquals(0, fallback.writes)
        assertEquals(0, buffer.position())
    }

    @Test fun noSourceEvidenceDoesNotFallBackEvenWithValidPcmFormat() {
        val fallback = RecordingFallback()
        val sink = BitPerfectAudioSink(RuntimeEnvironment.getApplication(), fallback, { true }, { null }, {})
        sink.configure(pcm24, 0, null)
        try { sink.handleBuffer(ByteBuffer.allocate(6), 0, 1); fail("Unknown source was accepted") }
        catch (_: AudioSink.WriteException) { }
        assertEquals(0, fallback.writes)
    }

    @Test fun compatibilityModeStillDelegatesToMedia3() {
        val fallback = RecordingFallback()
        val sink = BitPerfectAudioSink(RuntimeEnvironment.getApplication(), fallback, { false }, { null }, {})
        sink.configure(pcm24, 0, null)
        val buffer = ByteBuffer.wrap(ByteArray(6))
        assertTrue(sink.handleBuffer(buffer, 0, 1))
        assertEquals(1, fallback.configurations)
        assertEquals(1, fallback.writes)
        assertEquals(6, buffer.position())
    }
}
