package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Applies [ParametricEq] to raw PCM and hands back 32-bit float PCM.
 *
 * It is used by [EqualizerAudioSink], not as a Media3 `AudioProcessor`: when the sink outputs float
 * (as it does for 24/32-bit sources) Media3 skips the user-supplied processor chain entirely, and a
 * float-producing processor in that chain breaks the 16-bit-only silence-skipping processor behind
 * it. Working on the sink's input avoids both problems.
 */
@UnstableApi
class PcmEqualizer {
    @Volatile private var settings = EqSettings(false, emptyList())
    @Volatile private var version = 0
    private var eq: ParametricEq? = null
    private var appliedVersion = -1
    private var sampleRate = 0
    private var channels = 0
    private var encoding = C.ENCODING_INVALID
    private var output: ByteBuffer = ByteBuffer.allocate(0)
    private var scratch = FloatArray(0)

    val isEnabled: Boolean get() = settings.enabled

    /** Safe from any thread; the filters are rebuilt on the playback thread at the next buffer. */
    fun update(newSettings: EqSettings) {
        settings = newSettings
        version++
    }

    /** True when audio in [format] should go through the equalizer: enabled, raw PCM, a supported encoding. */
    fun wants(format: Format): Boolean = settings.enabled && format.sampleMimeType == MimeTypes.AUDIO_RAW &&
        format.pcmEncoding in SUPPORTED && format.channelCount in 1..8 && format.sampleRate > 0

    /** Begins a stream in [format] (call after [wants] returned true). */
    fun start(format: Format) {
        sampleRate = format.sampleRate
        channels = format.channelCount
        encoding = format.pcmEncoding
        eq = null
    }

    fun reset() { eq = null }

    /**
     * Consumes all of [input] and returns the equalized audio as float PCM. The returned buffer is reused by
     * the next call, so call this again only after the previous result was fully taken.
     */
    fun convert(input: ByteBuffer): ByteBuffer {
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
        val frames = input.remaining() / (bytesPerSample * channels)
        if (output.capacity() < frames * channels * 4) output = ByteBuffer.allocateDirect(frames * channels * 4).order(ByteOrder.nativeOrder())
        output.clear()
        if (frames == 0) { input.position(input.limit()); return output.also { it.limit(0) } }
        val current = eq
        if (current == null) {
            appliedVersion = version
            eq = ParametricEq(sampleRate, channels, settings)
        } else if (appliedVersion != version) {
            // Retune in place: rebuilding would zero the filter memory and click on every slider step.
            appliedVersion = version
            current.retune(settings)
        }
        val filter = requireNotNull(eq)
        var done = 0
        while (done < frames) {
            val chunk = minOf(CHUNK_FRAMES, frames - done)
            val count = chunk * channels
            if (scratch.size < count) scratch = FloatArray(count)
            for (i in 0 until count) scratch[i] = readSample(input)
            filter.process(scratch, chunk)
            for (i in 0 until count) output.putFloat(scratch[i])
            done += chunk
        }
        // A trailing partial frame cannot be decoded; drop it rather than replay it forever.
        input.position(input.limit())
        output.flip()
        return output
    }

    private fun readSample(buffer: ByteBuffer): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> {
            val value = (buffer.get().toInt() and 0xFF) or (buffer.get().toInt() shl 8)
            value / 32768f
        }
        C.ENCODING_PCM_24BIT -> {
            val value = (buffer.get().toInt() and 0xFF) or ((buffer.get().toInt() and 0xFF) shl 8) or (buffer.get().toInt() shl 16)
            value / 8388608f
        }
        C.ENCODING_PCM_32BIT -> {
            val value = (buffer.get().toInt() and 0xFF) or ((buffer.get().toInt() and 0xFF) shl 8) or
                ((buffer.get().toInt() and 0xFF) shl 16) or (buffer.get().toInt() shl 24)
            (value / 2147483648.0).toFloat()
        }
        else -> {
            val bits = (buffer.get().toInt() and 0xFF) or ((buffer.get().toInt() and 0xFF) shl 8) or
                ((buffer.get().toInt() and 0xFF) shl 16) or (buffer.get().toInt() shl 24)
            Float.fromBits(bits)
        }
    }

    private companion object {
        const val CHUNK_FRAMES = 2048
        val SUPPORTED = setOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)
    }
}
