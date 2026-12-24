package hires.vppdangngoan.vthiresaudio.feature.player

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors

/**
 * The loudness curve of a song, decoded once and kept as about 100 bytes in the cache folder.
 * Only files on this device are read, including downloaded Navidrome songs: a waveform is never
 * worth streaming a song a second time.
 */
internal object WaveformRepository {
    private const val MAX_FILES = 3_000
    private const val TIME_LIMIT_MS = 60_000L

    private class DecodingTooSlow : Exception()

    /** Songs given up on since the app started. Only touched on [decoder]. */
    private val tooSlow = HashSet<String>()

    /** One song at a time, below the priority of the UI and of playback. */
    private val decoder = Executors.newSingleThreadExecutor { task ->
        Thread({
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            task.run()
        }, "waveform").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    suspend fun load(context: Context, track: TrackEntity): FloatArray? {
        val file = File(File(context.cacheDir, "waveforms"), key(track))
        withContext(Dispatchers.IO) { stored(file) }?.let { return decodeWaveform(it) }
        // Skipping through songs, or just passing by this screen, should not start decoding.
        delay(1_500L)
        return withContext(decoder) {
            stored(file)?.let { return@withContext decodeWaveform(it) }
            if (file.name in tooSlow) return@withContext null
            val bars = try {
                extract(context, track.uri) ?: return@withContext null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: DecodingTooSlow) {
                // The device was busy, which says nothing about the song: try again another day.
                tooSlow += file.name
                DiagnosticLog.record(context, "waveform", "too slow codec=${track.codec}")
                return@withContext null
            } catch (error: Exception) {
                DiagnosticLog.record(context, "waveform", "${error.javaClass.simpleName} codec=${track.codec}")
                FloatArray(0)
            }
            // An empty file remembers that this song cannot be decoded.
            runCatching { save(file, if (bars.isEmpty()) ByteArray(0) else encodeWaveform(bars)) }
            bars.takeIf { it.isNotEmpty() }
        }
    }

    private fun stored(file: File): ByteArray? = runCatching { if (file.isFile) file.readBytes() else null }.getOrNull()

    private fun key(track: TrackEntity): String =
        MessageDigest.getInstance("SHA-256").digest("${track.uri}|${track.fileSize}|${track.modifiedAt}".toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }

    private fun save(file: File, bytes: ByteArray) {
        val folder = requireNotNull(file.parentFile)
        folder.mkdirs()
        val part = File(folder, file.name + ".part")
        part.writeBytes(bytes)
        part.renameTo(file)
        val files = folder.listFiles().orEmpty()
        if (files.size > MAX_FILES) files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES * 9 / 10).forEach { it.delete() }
    }

    /** Null when there is no local file to read; throws when there is one that cannot be decoded. */
    private suspend fun extract(context: Context, uri: String): FloatArray? {
        val extractor = MediaExtractor()
        try {
            when {
                uri.startsWith("navidrome://") -> {
                    val file = NavidromeDownloadManager(context).cachedFile(uri.removePrefix("navidrome://")) ?: return null
                    extractor.setDataSource(file.path)
                }
                uri.startsWith("content://") || uri.startsWith("file://") -> extractor.setDataSource(context, Uri.parse(uri), null)
                else -> return null
            }
            return decode(extractor)
        } finally { extractor.release() }
    }

    private suspend fun decode(extractor: MediaExtractor): FloatArray {
        val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/") }
        val format = extractor.getTrackFormat(index)
        val durationUs = format.getLong(MediaFormat.KEY_DURATION)
        require(durationUs > 0) { "unknown length" }
        extractor.selectTrack(index)
        val wave = WaveformBuilder(durationUs)
        val perBarUs = waveformSamplePerBarUs(durationUs)
        val codec = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var encoding = PCM_16
            var inputDone = false
            var bar = 0
            val deadline = SystemClock.elapsedRealtime() + TIME_LIMIT_MS
            while (true) {
                currentCoroutineContext().ensureActive()
                if (SystemClock.elapsedRealtime() > deadline) throw DecodingTooSlow()
                // Keeps every input buffer filled, so the decoder never waits for this thread.
                while (!inputDone) {
                    val input = codec.dequeueInputBuffer(0)
                    if (input < 0) break
                    val size = extractor.readSampleData(requireNotNull(codec.getInputBuffer(input)), 0)
                    if (size < 0) {
                        codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(input, 0, size, extractor.sampleTime.coerceAtLeast(0L), 0)
                        extractor.advance()
                    }
                }
                val output = codec.dequeueOutputBuffer(info, 5_000L)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val decoded = codec.outputFormat
                    encoding = if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING)) decoded.getInteger(MediaFormat.KEY_PCM_ENCODING) else PCM_16
                }
                if (output < 0) continue
                if (info.size > 0) codec.getOutputBuffer(output)?.let { buffer ->
                    buffer.position(info.offset).limit(info.offset + info.size)
                    val energy = pcmEnergy(buffer, encoding)
                    wave.add(info.presentationTimeUs, energy.sumOfSquares, energy.samples)
                }
                val ended = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                val timeUs = info.presentationTimeUs
                codec.releaseOutputBuffer(output, false)
                if (perBarUs == null) {
                    if (ended) break
                } else if (ended || timeUs >= bar * durationUs / WAVEFORM_BARS + perBarUs) {
                    if (++bar >= WAVEFORM_BARS) break
                    extractor.seekTo(bar * durationUs / WAVEFORM_BARS, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    codec.flush()
                    inputDone = false
                }
            }
        } finally { codec.release() }
        return requireNotNull(wave.build()) { "nothing decoded" }
    }
}

/** Null until the song's waveform is known, and for songs that have none. */
@Composable
internal fun rememberWaveform(track: TrackEntity?): FloatArray? {
    val context = LocalContext.current.applicationContext
    val waveform by produceState<FloatArray?>(null, track?.uri, track?.fileSize, track?.modifiedAt) {
        value = null
        if (track != null) value = WaveformRepository.load(context, track)
    }
    return waveform
}
