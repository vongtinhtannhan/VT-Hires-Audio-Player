package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.SilenceSkippingAudioProcessor
import java.nio.ByteBuffer

/**
 * Beta sink for little-endian PCM. Unsupported formats
 * and every AAudio failure remain on Media3's DefaultAudioSink.
 */
@UnstableApi
class ExclusivePcmAudioSink(
    private val context: Context,
    private val fallback: AudioSink,
    private val enabled: () -> Boolean,
    private val onStatus: (String) -> Unit,
) : ForwardingAudioSink(fallback) {
    private var exclusive = false
    private var playing = false
    private var sampleRate = 0
    private var channels = 0
    private var bytesPerFrame = 0
    private var basePresentationUs = C.TIME_UNSET
    private var endOfStream = false
    private var configuredFormat: Format? = null
    private var configuredBufferSize = 0
    private var configuredOutputChannels: IntArray? = null
    private val transferBuffer = ByteArray(16 * 1024)
    private var nativeFailureReported = false
    private var lastTelemetryAtMs = 0L
    private var pendingConfiguration: Triple<Format, Int, IntArray?>? = null
    private var nativeDeviceId = 0
    private var drained = false

    override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
        if (exclusive && hasPendingData()) {
            pendingConfiguration = Triple(inputFormat, specifiedBufferSize, outputChannels?.copyOf())
            return
        }
        closeExclusive()
        configuredFormat = inputFormat
        configuredBufferSize = specifiedBufferSize
        configuredOutputChannels = outputChannels?.copyOf()
        val enabledForUsb = enabled()
        val compatible = enabledForUsb && android.os.Build.VERSION.SDK_INT >= 26 &&
            inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            nativeEncoding(inputFormat.pcmEncoding) != 0 &&
            inputFormat.sampleRate > 0 &&
            inputFormat.channelCount in 1..2 && outputChannels == null &&
            inputFormat.encoderDelay == 0 && inputFormat.encoderPadding == 0
        if (!compatible) {
            val reason = when {
                !enabledForUsb -> "USB Hi-Fi tắt hoặc USB DAC không còn kết nối"
                inputFormat.sampleMimeType != MimeTypes.AUDIO_RAW -> "decoder output ${inputFormat.sampleMimeType ?: "unknown"}, không phải PCM raw"
                nativeEncoding(inputFormat.pcmEncoding) == 0 -> "PCM ${inputFormat.pcmEncoding}, phiên bản Android không hỗ trợ native format này"
                inputFormat.sampleRate <= 0 || inputFormat.channelCount !in 1..2 -> "format không hỗ trợ: ${inputFormat.sampleRate} Hz · ${inputFormat.channelCount} ch"
                else -> "có map kênh tùy chỉnh, beta tạm dùng Media3"
            }
            onStatus("AAudio PCM callback beta fallback về Media3: $reason")
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        val usb = selectedUsbOutput()
        if (usb == null) {
            onStatus("AAudio PCM beta fallback: USB DAC không còn kết nối")
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        val result = AAudioExclusiveOutput.open(usb.id, inputFormat.sampleRate, inputFormat.channelCount, nativeEncoding(inputFormat.pcmEncoding))
        if (!result.exclusiveGranted) {
            onStatus("AAudio PCM beta fallback: ${result.message}")
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        // Input PCM frames must have exactly the layout accepted by the native
        // stream.  Do not feed a differently negotiated stream: it would make
        // the audio run at a wrong speed or corrupt channel boundaries.
        if (result.sampleRate != inputFormat.sampleRate || result.channelCount != inputFormat.channelCount) {
            AAudioExclusiveOutput.close()
            onStatus(
                "AAudio PCM beta fallback về Media3: Android đổi profile " +
                    "${inputFormat.sampleRate} Hz · ${inputFormat.channelCount} ch → " +
                    "${result.sampleRate} Hz · ${result.channelCount} ch",
            )
            super.configure(inputFormat, specifiedBufferSize, outputChannels)
            return
        }
        exclusive = true
        nativeDeviceId = usb.id
        sampleRate = result.sampleRate
        channels = result.channelCount
        bytesPerFrame = channels * UsbPcmPolicy.bytesPerSample(inputFormat.pcmEncoding)
        basePresentationUs = C.TIME_UNSET
        endOfStream = false
        drained = false
        nativeFailureReported = false
        lastTelemetryAtMs = 0L
        onStatus(
            "AAudio PCM beta callback queue: nguồn ${inputFormat.sampleRate} Hz · " +
                "${inputFormat.channelCount} ch → stream ${result.sampleRate} Hz · " +
                "${result.channelCount} ch · ${result.format}",
        )
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        pendingConfiguration?.let { (format, size, outputChannels) ->
            if (hasPendingData()) return false
            pendingConfiguration = null
            configure(format, size, outputChannels)
            if (playing) play()
        }
        if (!exclusive) return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (AAudioExclusiveOutput.status().deviceId != nativeDeviceId) return fallbackToMedia3(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (basePresentationUs == C.TIME_UNSET) basePresentationUs = presentationTimeUs
        val writable = minOf(buffer.remaining() - (buffer.remaining() % bytesPerFrame), transferBuffer.size - (transferBuffer.size % bytesPerFrame))
        if (writable == 0) {
            if (buffer.hasRemaining()) throw AudioSink.WriteException(android.media.AudioTrack.ERROR_BAD_VALUE, requireNotNull(configuredFormat), false)
            return true
        }
        val source = buffer.duplicate()
        source.get(transferBuffer, 0, writable)
        val written = AAudioExclusiveOutput.write(transferBuffer, writable, bytesPerFrame)
        if (written < 0) return fallbackToMedia3(buffer, presentationTimeUs, encodedAccessUnitCount)
        if (written > 0) buffer.position(buffer.position() + written)
        if (playing && !AAudioExclusiveOutput.play()) return fallbackToMedia3(buffer, presentationTimeUs, encodedAccessUnitCount)
        publishTelemetryIfDue()
        return !buffer.hasRemaining()
    }

    override fun play() {
        playing = true
        if (exclusive) {
            if (!AAudioExclusiveOutput.play()) {
                onStatus("AAudio PCM beta không khởi động được; đang quay về Media3")
                val format = configuredFormat
                val outputChannels = configuredOutputChannels?.copyOf()
                val bufferSize = configuredBufferSize
                closeExclusive()
                if (format != null) super.configure(format, bufferSize, outputChannels)
                super.play()
            }
        } else super.play()
    }

    override fun pause() {
        playing = false
        if (exclusive) AAudioExclusiveOutput.pause() else super.pause()
    }

    override fun flush() {
        if (exclusive) {
            val next = pendingConfiguration
            val format = next?.first ?: requireNotNull(configuredFormat)
            val bufferSize = next?.second ?: configuredBufferSize
            val outputChannels = next?.third ?: configuredOutputChannels?.copyOf()
            val resume = playing
            closeExclusive()
            pendingConfiguration = null
            configure(format, bufferSize, outputChannels)
            if (resume) play()
        } else super.flush()
    }

    override fun reset() {
        pendingConfiguration = null
        closeExclusive()
        super.reset()
    }

    override fun release() { closeExclusive(); super.release() }

    override fun supportsFormat(format: Format): Boolean = getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    override fun getFormatSupport(format: Format): Int = if (enabled() &&
        format.sampleMimeType == MimeTypes.AUDIO_RAW && nativeEncoding(format.pcmEncoding) != 0) {
        AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
    } else super.getFormatSupport(format)

    override fun playToEndOfStream() {
        if (exclusive) {
            endOfStream = true
            AAudioExclusiveOutput.endOfStream()
            if (playing) AAudioExclusiveOutput.play()
        } else super.playToEndOfStream()
    }

    override fun isEnded(): Boolean {
        if (!exclusive) return super.isEnded()
        if (!endOfStream || hasPendingData()) return false
        if (!drained) {
            drained = true
            AAudioExclusiveOutput.pause()
            onStatus("AAudio PCM beta đã phát hết; bit-perfect chưa xác minh")
        }
        return true
    }

    override fun hasPendingData(): Boolean = if (exclusive) {
        val status = AAudioExclusiveOutput.status()
        status.healthy && status.pendingFrames > 0
    } else super.hasPendingData()

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (!exclusive || basePresentationUs == C.TIME_UNSET || sampleRate <= 0) return super.getCurrentPositionUs(sourceEnded)
        return basePresentationUs + AAudioExclusiveOutput.playedContentFrames() * 1_000_000L / sampleRate
    }

    private fun closeExclusive() {
        if (exclusive) AAudioExclusiveOutput.close()
        exclusive = false
        nativeDeviceId = 0
        sampleRate = 0
        channels = 0
        bytesPerFrame = 0
        basePresentationUs = C.TIME_UNSET
        configuredFormat = null
        configuredOutputChannels = null
    }

    private fun fallbackToMedia3(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        val error = AAudioExclusiveOutput.status().error.ifBlank { "unknown" }
        val format = configuredFormat
        val outputChannels = configuredOutputChannels?.copyOf()
        val bufferSize = configuredBufferSize
        closeExclusive()
        if (!nativeFailureReported) {
            nativeFailureReported = true
            onStatus("AAudio PCM beta fallback về Media3: $error")
        }
        if (format != null) super.configure(format, bufferSize, outputChannels)
        if (playing) super.play()
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    private fun publishTelemetryIfDue() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastTelemetryAtMs < 2_000L) return
        lastTelemetryAtMs = now
        val state = AAudioExclusiveOutput.status()
        if (!state.healthy) {
            onStatus("AAudio PCM beta lỗi: ${state.error} · đang fallback Media3")
            return
        }
        onStatus(
            "AAudio PCM beta callback queue: nguồn $sampleRate Hz · $channels ch → " +
                "stream $sampleRate Hz · $channels ch · " +
                "queue ${state.queuedFrames} frames · underrun ${state.underrunFrames}" +
                (if (state.deviceId > 0) " · device ${state.deviceId}" else "") +
                (if (state.hardwareSampleRate > 0) " · hardware ${state.hardwareSampleRate} Hz · ${state.hardwareChannels} ch · encoding ${state.hardwareEncoding}" else " · hardware format chưa xác minh"),
        )
    }

    private fun selectedUsbOutput(): AudioDeviceInfo? {
        val manager = context.getSystemService(AudioManager::class.java)
        return manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull(::isUsbOutput)
    }

    private fun nativeEncoding(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 1
        C.ENCODING_PCM_FLOAT -> 2
        C.ENCODING_PCM_24BIT -> if (android.os.Build.VERSION.SDK_INT >= 31) 3 else 0
        C.ENCODING_PCM_32BIT -> if (android.os.Build.VERSION.SDK_INT >= 31) 4 else 0
        else -> 0
    }

    private fun isUsbOutput(device: AudioDeviceInfo): Boolean =
        device.type == AudioDeviceInfo.TYPE_USB_DEVICE || device.type == AudioDeviceInfo.TYPE_USB_HEADSET
}

@UnstableApi
class UsbExclusiveRenderersFactory(
    context: Context,
    private val enabled: () -> Boolean,
    private val onStatus: (String) -> Unit,
    private val silenceSkippingEnabled: () -> Boolean = { false },
    private val hiFiEnabled: () -> Boolean = enabled,
    private val strict: () -> Boolean = { false },
    private val onPcmState: (UsbPcmState) -> Unit = {},
) : androidx.media3.exoplayer.DefaultRenderersFactory(context) {
    private var sourceFormat: Format? = null
    private var codecSourceFormat: Format? = null

    init { setEnableAudioFloatOutput(true) }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: android.os.Handler,
        eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
        out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>,
    ) {
        out.add(object : androidx.media3.exoplayer.audio.MediaCodecAudioRenderer(
            context, codecAdapterFactory, mediaCodecSelector, enableDecoderFallback, eventHandler, eventListener, audioSink,
        ) {
            override fun onInputFormatChanged(formatHolder: androidx.media3.exoplayer.FormatHolder): androidx.media3.exoplayer.DecoderReuseEvaluation? {
                codecSourceFormat = formatHolder.format
                return super.onInputFormatChanged(formatHolder)
            }
            override fun onOutputFormatChanged(format: Format, mediaFormat: android.media.MediaFormat?) {
                sourceFormat = format
                super.onOutputFormatChanged(format, mediaFormat)
            }
        })
    }
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val fallbackBuilder = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioTrackProvider { config, attributes, sessionId, providerContext ->
                val track = DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, sessionId, providerContext)
                track.addOnRoutingChangedListener({ routing ->
                    val device = routing.routedDevice
                    onPcmState(UsbPcmState(
                        verdict = UsbPcmVerdict.COMPATIBLE,
                        message = "Media3/AudioTrack: route thực tế ${device?.productName ?: "chưa xác minh"}; bit-perfect chưa xác minh",
                        deviceId = device?.id ?: 0, sampleRate = config.sampleRate,
                        channels = Integer.bitCount(config.channelConfig), encoding = config.encoding,
                    ))
                }, android.os.Handler(android.os.Looper.getMainLooper()))
                track
            }
        if (silenceSkippingEnabled() && !hiFiEnabled()) fallbackBuilder.setAudioProcessors(arrayOf(SilenceSkippingAudioProcessor()))
        val fallback = fallbackBuilder.build()
        val beta = ExclusivePcmAudioSink(context, fallback, enabled, onStatus)
        return BitPerfectAudioSink(context, beta, strict, { sourceFormat }, onPcmState, hiFiEnabled, { codecSourceFormat })
    }
}
