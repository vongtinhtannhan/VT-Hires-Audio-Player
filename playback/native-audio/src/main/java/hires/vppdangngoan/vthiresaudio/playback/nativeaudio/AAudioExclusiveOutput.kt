package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

data class AAudioPcmOutputStatus(
    val error: String,
    val underrunFrames: Long,
    val queuedFrames: Long,
    val presentedFrames: Long,
    val deviceId: Int,
    val pendingFrames: Long = queuedFrames,
    val hardwareSampleRate: Int = 0,
    val hardwareChannels: Int = 0,
    val hardwareEncoding: Int = 0,
) {
    val healthy: Boolean get() = error == "AAUDIO_OK"
}

/** Copies whole PCM frames without sample conversion. */
internal object AAudioExclusiveOutput {
    fun open(deviceId: Int, sampleRate: Int, channels: Int, encoding: Int): AAudioExclusiveProbeResult =
        parse(NativeBridge.open(deviceId, sampleRate, channels, encoding))

    fun write(buffer: ByteArray, byteCount: Int, bytesPerFrame: Int): Int =
        NativeBridge.write(buffer, 0, byteCount, bytesPerFrame)

    fun play(): Boolean = NativeBridge.play() == 0
    fun pause() { NativeBridge.pause() }
    fun close() { NativeBridge.close() }
    fun framesRead(): Long = NativeBridge.framesRead()
    fun framesWritten(): Long = NativeBridge.framesWritten()
    fun playedContentFrames(): Long = NativeBridge.playedContentFrames()
    fun endOfStream() { NativeBridge.endOfStream() }
    fun status(): AAudioPcmOutputStatus {
        val parts = NativeBridge.status().split('|')
        return AAudioPcmOutputStatus(
            error = parts.getOrNull(0).orEmpty(),
            underrunFrames = parts.getOrNull(1)?.toLongOrNull() ?: 0,
            queuedFrames = parts.getOrNull(2)?.toLongOrNull() ?: 0,
            presentedFrames = parts.getOrNull(3)?.toLongOrNull() ?: 0,
            deviceId = parts.getOrNull(4)?.toIntOrNull() ?: 0,
            pendingFrames = parts.getOrNull(5)?.toLongOrNull() ?: 0,
            hardwareSampleRate = parts.getOrNull(6)?.toIntOrNull() ?: 0,
            hardwareChannels = parts.getOrNull(7)?.toIntOrNull() ?: 0,
            hardwareEncoding = parts.getOrNull(8)?.toIntOrNull() ?: 0,
        )
    }

    private fun parse(value: String): AAudioExclusiveProbeResult {
        val fields = value.split('|', limit = 6)
        if (fields.size < 6) return AAudioExclusiveProbeResult(false, false, message = "Kết quả AAudio không hợp lệ: $value")
        return AAudioExclusiveProbeResult(
            attempted = fields[0] == "1",
            exclusiveGranted = fields[1] == "1",
            sampleRate = fields[2].toIntOrNull() ?: 0,
            channelCount = fields[3].toIntOrNull() ?: 0,
            format = fields[4],
            message = fields[5],
        )
    }

    private object NativeBridge {
        init { System.loadLibrary("vthires_aaudio_probe") }
        external fun open(deviceId: Int, sampleRate: Int, channels: Int, encoding: Int): String
        external fun write(buffer: ByteArray, offsetBytes: Int, byteCount: Int, bytesPerFrame: Int): Int
        external fun play(): Int
        external fun pause()
        external fun close()
        external fun framesRead(): Long
        external fun framesWritten(): Long
        external fun playedContentFrames(): Long
        external fun endOfStream()
        external fun status(): String
    }
}
