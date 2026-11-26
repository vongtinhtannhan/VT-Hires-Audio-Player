package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.media.AudioTrack
import android.os.Build
import android.annotation.TargetApi
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer

/** Strict output: no fallback, no PCM conversion, and a mixer lease for the exact decoder format. */
@UnstableApi
internal class BitPerfectAudioSink(
    private val context: Context,
    fallback: AudioSink,
    private val strict: () -> Boolean,
    private val sourceFormat: () -> Format?,
    private val onState: (UsbPcmState) -> Unit,
    private val hiFi: () -> Boolean = strict,
    private val codecSourceFormat: () -> Format? = sourceFormat,
) : ForwardingAudioSink(fallback) {
    private var track: AudioTrack? = null
    private var format: Format? = null
    private var device: AudioDeviceInfo? = null
    private var attributes = AudioAttributes.DEFAULT
    private var sessionId = 0
    private var playing = false
    private var ended = false
    private var baseUs = C.TIME_UNSET
    private var submittedFrames = 0L
    private var previousHead = 0L
    private var headWraps = 0L
    private var lease: MixerLease? = null
    @Volatile private var lastState: UsbPcmState? = null
    private var focusBlocked = false
    private var outputEncoding = 0
    private var packed: ByteBuffer? = null
    private var packedSourceBytes = 0
    @Volatile private var routeOrMixerInvalid = false

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int {
        if (!strict()) return super.getFormatSupport(format)
        return if (format.sampleMimeType == MimeTypes.AUDIO_RAW && UsbPcmPolicy.bytesPerSample(format.pcmEncoding) > 0 &&
            !(format.pcmEncoding == C.ENCODING_PCM_FLOAT && codecSourceFormat()?.let(UsbPcmPolicy::sourceBits) == 32)) {
            AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        } else AudioSink.SINK_FORMAT_UNSUPPORTED
    }

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (!strict()) {
            close()
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        // Creation is deferred to handleBuffer: configure may arrive while the previous track drains.
        if (track != null && hasPendingData()) pendingFormat = inputFormat else {
            close()
            format = inputFormat
        }
        if (outputChannels != null && (outputChannels.size != inputFormat.channelCount || !outputChannels.indices.all { outputChannels[it] == it })) {
            blockConfiguration("Strict không cho phép trộn/map kênh", inputFormat)
        }
        if (inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW || inputFormat.channelCount !in 1..2 ||
            inputFormat.sampleRate <= 0 || UsbPcmPolicy.bytesPerSample(inputFormat.pcmEncoding) == 0) {
            blockConfiguration("Strict chỉ hỗ trợ PCM little-endian mono/stereo nguyên độ phân giải", inputFormat)
        }
        if (inputFormat.encoderDelay != 0 || inputFormat.encoderPadding != 0) {
            blockConfiguration("Strict chưa hỗ trợ định dạng cần cắt encoder delay/padding", inputFormat)
        }
        if (Build.VERSION.SDK_INT < 34) blockConfiguration("Strict cần Android 14+ và USB DAC hỗ trợ BIT_PERFECT; máy này chưa xác minh được", inputFormat)
        ended = false
    }

    private var pendingFormat: Format? = null

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (!strict() && track == null && format == null) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        pendingFormat?.let { next ->
            if (hasPendingData()) return false
            close()
            format = next
            pendingFormat = null
        }
        val current = format ?: return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (routeOrMixerInvalid) return failWrite("Route hoặc mixer BIT_PERFECT đã thay đổi", current)
        // Ducked by audio focus: hold the samples (the track is paused) until gain returns to unity.
        if (focusBlocked) return false
        if (!strict()) return failWrite("Chế độ đầu ra đã đổi; cần khởi tạo lại stream", current)
        UsbPcmPolicy.sourceMismatch(sourceFormat(), current)?.let { return failWrite(it, current) }
        if (Build.VERSION.SDK_INT < 34) return failWrite("Không có API BIT_PERFECT", current)
        if (track == null) {
            try { open(current) } catch (error: Exception) {
                return failWrite(error.message ?: "Không mở được USB bit-perfect", current)
            }
        }
        val active = requireNotNull(track)
        if (!runCatching { lease?.valid() == true }.getOrDefault(false)) return failWrite("BIT_PERFECT đã bị thu hồi hoặc đổi profile", current)
        val route = active.routedDevice
        if (route != null && route.id != device?.id) return failWrite("Stream đã đổi khỏi USB DAC được chọn", current)
        if (active.underrunCount > 0) return failWrite("USB AudioTrack underrun; Strict đã dừng", current)
        val frameBytes = UsbPcmPolicy.bytesPerSample(current.pcmEncoding) * current.channelCount
        if (buffer.remaining() % frameBytes != 0) return failWrite("PCM buffer không đủ nguyên frame", current)
        if (baseUs == C.TIME_UNSET) baseUs = rebasedStartUs(presentationTimeUs, submittedFrames, current.sampleRate)
        val writeBuffer: ByteBuffer
        if (outputEncoding != current.pcmEncoding) {
            if (packed == null) {
                packedSourceBytes = minOf(buffer.remaining(), 16_384 / frameBytes * frameBytes)
                try {
                    packed = LosslessPcmPacking.floatToInteger(buffer, packedSourceBytes, UsbPcmPolicy.bytesPerSample(outputEncoding) * 8)
                } catch (error: IllegalArgumentException) {
                    return failWrite(error.message ?: "Không thể đóng gói PCM không mất dữ liệu", current)
                }
            }
            writeBuffer = requireNotNull(packed)
        } else writeBuffer = buffer
        val written = active.write(writeBuffer, writeBuffer.remaining(), AudioTrack.WRITE_NON_BLOCKING)
        if (written < 0) return failWrite("USB AudioTrack write lỗi $written", current)
        submittedFrames += written / (UsbPcmPolicy.bytesPerSample(outputEncoding) * current.channelCount)
        if (packed != null && !writeBuffer.hasRemaining()) {
            buffer.position(buffer.position() + packedSourceBytes)
            packed = null
        }
        if (playing && active.playState != AudioTrack.PLAYSTATE_PLAYING && submittedFrames > 0) active.play()
        publish(UsbPcmState(
            verdict = if (active.routedDevice?.id == device?.id) UsbPcmVerdict.SYSTEM_BIT_PERFECT else UsbPcmVerdict.UNKNOWN,
            message = if (active.routedDevice?.id == device?.id) "Hệ thống cấp BIT_PERFECT cho PCM decoder; chưa đo tín hiệu số tại DAC" else "Đã cấp BIT_PERFECT; chờ xác nhận route của AudioTrack",
            deviceId = active.routedDevice?.id ?: 0, sampleRate = current.sampleRate,
            channels = current.channelCount, encoding = outputEncoding,
        ))
        return !buffer.hasRemaining()
    }

    @TargetApi(34)
    private fun open(current: Format) {
        val usb = context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            ?: error("Chưa kết nối USB DAC")
        val requested = AudioFormat.Builder().setSampleRate(current.sampleRate)
            .setChannelMask(if (current.channelCount == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO)
            .setEncoding(UsbPcmPolicy.platformEncoding(current.pcmEncoding)).build()
        val platformAttributes = attributes.audioAttributesV21.audioAttributes
        val acquired = MixerLease(context.getSystemService(AudioManager::class.java), platformAttributes, usb, requested,
            allowFloatPacking = current.pcmEncoding == C.ENCODING_PCM_FLOAT && (sourceFormat()?.let(UsbPcmPolicy::sourceBits) ?: 0) in 1..24,
            onInvalid = { invalidateLiveOutput() })
        lease = acquired
        acquired.acquire()
        val output = acquired.outputFormat
        outputEncoding = when (output.encoding) {
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT
            AudioFormat.ENCODING_PCM_32BIT -> C.ENCODING_PCM_32BIT
            else -> current.pcmEncoding
        }
        val minimum = AudioTrack.getMinBufferSize(current.sampleRate, output.channelMask, output.encoding)
        check(minimum > 0) { "AudioTrack không hỗ trợ format nguồn" }
        val frameBytes = UsbPcmPolicy.bytesPerSample(outputEncoding) * current.channelCount
        val bufferSize = maxOf(minimum * 4, current.sampleRate / 10 * frameBytes)
        val created = AudioTrack.Builder().setAudioAttributes(platformAttributes).setAudioFormat(output)
            .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(bufferSize)
            .setSessionId(sessionId).build()
        track = created
        device = usb
        check(created.state == AudioTrack.STATE_INITIALIZED && created.setPreferredDevice(usb)) { "Không gán được AudioTrack cho USB DAC" }
        created.addOnRoutingChangedListener({ routing ->
            if (track === created && routing.routedDevice?.id != usb.id) invalidateLiveOutput()
        }, android.os.Handler(android.os.Looper.getMainLooper()))
        created.setVolume(1f)
    }

    private fun invalidateLiveOutput() {
        routeOrMixerInvalid = true
        runCatching { track?.pause() }
        publish(UsbPcmState(UsbPcmVerdict.BLOCKED, "Route hoặc mixer BIT_PERFECT đã thay đổi; Strict đã dừng"))
    }

    override fun play() {
        playing = true
        if (format == null) super.play() else if (submittedFrames > 0) track?.play()
    }

    override fun pause() {
        playing = false
        if (format == null) super.pause() else track?.pause()
    }

    override fun playToEndOfStream() {
        if (format == null) super.playToEndOfStream() else {
            ended = true
            // Short tracks must not wait forever for the initial AudioTrack buffer to fill.
            if (Build.VERSION.SDK_INT >= 31) track?.setStartThresholdInFrames(1)
            if (playing && submittedFrames > 0) track?.play()
        }
    }

    override fun hasPendingData(): Boolean = if (format == null) super.hasPendingData() else submittedFrames > playedFrames()
    override fun isEnded(): Boolean {
        if (format == null) return super.isEnded()
        if (!ended || hasPendingData()) return false
        if (lease != null) {
            // Keep the final playback head for the renderer clock, but release mixer ownership.
            runCatching { track?.pause() }
            if (Build.VERSION.SDK_INT >= 34) lease?.close()
            lease = null
            publish(UsbPcmState(message = "Đã phát hết PCM và trả profile mixer USB"))
        }
        return true
    }

    private fun playedFrames(): Long {
        val raw = (track?.playbackHeadPosition?.toLong() ?: 0L) and 0xffffffffL
        if (raw < previousHead) headWraps++
        previousHead = raw
        return minOf(submittedFrames, raw + (headWraps shl 32))
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val current = format ?: return super.getCurrentPositionUs(sourceEnded)
        return if (baseUs == C.TIME_UNSET) C.TIME_UNSET else baseUs + playedFrames() * 1_000_000L / current.sampleRate
    }

    override fun handleDiscontinuity() {
        if (format == null) super.handleDiscontinuity() else baseUs = C.TIME_UNSET
    }

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        attributes = audioAttributes
        super.setAudioAttributes(audioAttributes)
    }

    override fun setAudioSessionId(audioSessionId: Int) { sessionId = audioSessionId; super.setAudioSessionId(audioSessionId) }
    override fun setVolume(volume: Float) {
        if (format == null) super.setVolume(volume)
        else if (volume != 1f) {
            // Strict never scales samples: a duck pauses output instead, and the next unity volume resumes it.
            focusBlocked = true
            track?.pause()
            publish(UsbPcmState(UsbPcmVerdict.UNKNOWN, "Strict tạm dừng trong lúc audio focus giảm âm lượng; sẽ phát tiếp khi hết"))
        } else if (focusBlocked) {
            focusBlocked = false
            if (playing && submittedFrames > 0) track?.play()
        }
    }
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        super.setPlaybackParameters(if (hiFi()) PlaybackParameters.DEFAULT else playbackParameters)
    }
    override fun getPlaybackParameters(): PlaybackParameters = if (hiFi()) PlaybackParameters.DEFAULT else super.getPlaybackParameters()
    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) { super.setSkipSilenceEnabled(!hiFi() && skipSilenceEnabled) }
    override fun getSkipSilenceEnabled(): Boolean = !hiFi() && super.getSkipSilenceEnabled()

    override fun flush() {
        val previous = pendingFormat ?: format
        close()
        pendingFormat = null
        super.flush()
        if (strict()) format = previous
    }
    override fun reset() { close(); pendingFormat = null; super.reset() }
    override fun release() { close(); super.release() }

    private fun close() {
        track?.let { active -> runCatching { active.pause(); active.flush() }; active.release() }
        track = null
        if (Build.VERSION.SDK_INT >= 34) lease?.close()
        lease = null
        device = null
        format = null
        baseUs = C.TIME_UNSET
        submittedFrames = 0
        previousHead = 0
        headWraps = 0
        ended = false
        focusBlocked = false
        routeOrMixerInvalid = false
        packed = null
        packedSourceBytes = 0
        outputEncoding = 0
        if (lastState?.verdict != UsbPcmVerdict.BLOCKED) publish(UsbPcmState(message = "Đã đóng/đổi stream; chờ xác minh phiên phát"))
    }

    private fun publish(state: UsbPcmState) { if (lastState != state) { lastState = state; onState(state) } }
    private fun blockConfiguration(reason: String, format: Format): Nothing {
        closeAfterFailure()
        publish(UsbPcmState(UsbPcmVerdict.BLOCKED, reason))
        throw AudioSink.ConfigurationException(reason, format)
    }
    private fun failWrite(reason: String, format: Format): Nothing {
        closeAfterFailure()
        publish(UsbPcmState(UsbPcmVerdict.BLOCKED, reason))
        throw AudioSink.WriteException(AudioTrack.ERROR_INVALID_OPERATION, format, false)
    }
    private fun closeAfterFailure() { close() }
}

/** The clock adds every played frame to this base, so a later buffer must discount those already submitted. */
internal fun rebasedStartUs(presentationTimeUs: Long, submittedFrames: Long, sampleRate: Int): Long =
    presentationTimeUs - submittedFrames * 1_000_000L / sampleRate

@TargetApi(34)
private class MixerLease(
    private val manager: AudioManager,
    private val attributes: android.media.AudioAttributes,
    private val device: AudioDeviceInfo,
    private val format: AudioFormat,
    private val allowFloatPacking: Boolean,
    private val onInvalid: () -> Unit,
) {
    private var owned: AudioMixerAttributes? = null
    private var registered = false
    private val listener = AudioManager.OnPreferredMixerAttributesChangedListener { changedAttributes, changedDevice, _ ->
        if (owned != null && changedDevice.id == device.id && changedAttributes == attributes && !runCatching { valid() }.getOrDefault(false)) onInvalid()
    }
    val outputFormat: AudioFormat get() = requireNotNull(owned).format
    fun acquire() {
        val candidates = manager.getSupportedMixerAttributes(device).filter {
            it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT &&
                it.format.sampleRate == format.sampleRate && it.format.channelMask == format.channelMask
        }
        val profile = candidates.firstOrNull { it.format == format } ?: candidates.firstOrNull {
            allowFloatPacking && it.format.encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED
        } ?: candidates.firstOrNull {
            allowFloatPacking && it.format.encoding == AudioFormat.ENCODING_PCM_32BIT
        } ?: error("DAC/Android không cấp BIT_PERFECT cho ${format.sampleRate} Hz · encoding ${format.encoding}")
        check(manager.setPreferredMixerAttributes(attributes, device, profile)) { "Android từ chối BIT_PERFECT" }
        owned = profile
        check(valid()) { "Không xác minh được mixer BIT_PERFECT" }
        manager.addOnPreferredMixerAttributesChangedListener(
            java.util.concurrent.Executor { command -> android.os.Handler(android.os.Looper.getMainLooper()).post(command) }, listener)
        registered = true
    }
    fun valid(): Boolean = owned != null && manager.getPreferredMixerAttributes(attributes, device) == owned
    fun close() {
        if (registered) { manager.removeOnPreferredMixerAttributesChangedListener(listener); registered = false }
        if (owned != null) runCatching { if (valid()) manager.clearPreferredMixerAttributes(attributes, device) }
        owned = null
    }
}
