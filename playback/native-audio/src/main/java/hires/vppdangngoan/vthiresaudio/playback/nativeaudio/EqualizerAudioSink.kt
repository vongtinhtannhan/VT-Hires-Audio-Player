package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/**
 * Runs raw PCM through [PcmEqualizer] before the wrapped sink, which then receives float PCM.
 *
 * Whether a stream is equalized is decided in [configure] (track start, or restart after the equalizer
 * is switched on or off); band gains change live. A stream that is not equalized (equalizer off,
 * compressed passthrough) goes to the delegate untouched, so this wrapper does nothing in that case.
 * Wrap only the regular sink: the bit-perfect paths must never see it.
 */
@UnstableApi
class EqualizerAudioSink(delegate: AudioSink, private val equalizer: PcmEqualizer) : ForwardingAudioSink(delegate) {
    private var active = false
    /** Converted audio the delegate has not fully taken yet; offered again on the next call. */
    private var pending: ByteBuffer? = null

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        pending = null
        if (equalizer.wants(inputFormat)) {
            equalizer.start(inputFormat)
            active = true
            super.configure(inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build(), specifiedBufferSize, outputChannels)
        } else {
            active = false
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
        }
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!active) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        // The input is consumed once; when the delegate only takes part of it the same converted
        // buffer is offered again, as Media3 requires for a partially accepted buffer.
        val converted = pending ?: equalizer.convert(buffer).also { pending = it }
        val taken = super.handleBuffer(converted, presentationTimeUs, encodedAccessUnitCount)
        if (taken) pending = null
        return taken
    }

    override fun flush() {
        pending = null
        equalizer.reset()
        super.flush()
    }

    override fun reset() {
        pending = null
        active = false
        equalizer.reset()
        super.reset()
    }
}
