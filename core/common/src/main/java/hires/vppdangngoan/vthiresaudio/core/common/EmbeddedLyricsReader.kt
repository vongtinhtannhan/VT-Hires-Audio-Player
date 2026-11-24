package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import android.net.Uri
import java.io.FileInputStream
import java.nio.charset.Charset

/**
 * Lyrics stored inside the audio file: ID3v2 `USLT` (MP3 and other ID3-tagged files) and the Vorbis
 * comments of FLAC (`LYRICS`, `UNSYNCEDLYRICS`, `SYNCEDLYRICS`). Reads are sparse, so artwork and audio
 * are never loaded, and every size is bounded. Ogg/Opus and MP4 are not read. When a file has several
 * candidates the one with LRC timestamps wins.
 */
object EmbeddedLyricsReader {
    private const val MAX_FRAME_BYTES = 512 * 1024
    private const val MAX_COMMENT_BYTES = 2 * 1024 * 1024
    private const val MAX_CHARS = 1_000_000
    private val timestamp = Regex("\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?]")
    private val flacKeys = setOf("LYRICS", "UNSYNCEDLYRICS", "UNSYNCED LYRICS", "SYNCEDLYRICS")

    fun isSynced(text: String): Boolean = timestamp.containsMatchIn(text)

    fun read(context: Context, uri: Uri): String? = try {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { input ->
                read { offset, count ->
                    input.channel.position(descriptor.startOffset + offset)
                    val buffer = ByteArray(count)
                    var used = 0
                    while (used < count) {
                        val n = input.read(buffer, used, count - used)
                        if (n <= 0) break
                        used += n
                    }
                    buffer.copyOf(used)
                }
            }
        }
    } catch (_: java.io.IOException) { null }
      catch (_: SecurityException) { null }

    fun read(readAt: (Long, Int) -> ByteArray): String? {
        val header = readAt(0, 10)
        return when {
            header.size >= 4 && String(header, 0, 4, Charsets.ISO_8859_1) == "fLaC" -> fromFlac(readAt)
            header.size == 10 && String(header, 0, 3, Charsets.ISO_8859_1) == "ID3" -> fromId3(header, readAt)
            else -> null
        }
    }

    private fun best(candidates: List<String>): String? =
        (candidates.firstOrNull(::isSynced) ?: candidates.firstOrNull())?.take(MAX_CHARS)

    private fun clean(text: String): String? =
        text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').trim().takeIf { it.isNotEmpty() }

    // ---- ID3v2 ----

    private fun syncsafe(bytes: ByteArray, offset: Int, count: Int): Long {
        var value = 0L
        repeat(count) {
            val b = bytes[offset + it].toInt() and 255
            if (b > 127) return -1
            value = (value shl 7) or b.toLong()
        }
        return value
    }

    private fun plainInt(bytes: ByteArray, offset: Int, count: Int): Long {
        var value = 0L
        repeat(count) { value = (value shl 8) or (bytes[offset + it].toLong() and 255) }
        return value
    }

    private fun fromId3(header: ByteArray, readAt: (Long, Int) -> ByteArray): String? {
        val version = header[3].toInt()
        val flags = header[5].toInt()
        if (version !in 2..4 || (version == 2 && flags and 0x40 != 0)) return null
        // Tag-wide unsynchronisation of v2.2/v2.3 changes frame offsets; not worth guessing.
        if (version <= 3 && flags and 0x80 != 0) return null
        val tagSize = syncsafe(header, 6, 4)
        if (tagSize < 0) return null
        val end = 10L + tagSize
        var position = 10L
        if (version >= 3 && flags and 0x40 != 0) {
            val ext = readAt(position, 4)
            if (ext.size != 4) return null
            val length = if (version == 4) syncsafe(ext, 0, 4) else plainInt(ext, 0, 4)
            if (length < 4) return null
            position += length + if (version == 3) 4 else 0
        }
        val candidates = mutableListOf<String>()
        val headerSize = if (version == 2) 6 else 10
        val idLength = if (version == 2) 3 else 4
        var frames = 0
        while (frames++ < 1024 && position + headerSize <= end) {
            val frame = readAt(position, headerSize)
            if (frame.size != headerSize || frame[0] == 0.toByte()) break
            val id = String(frame, 0, idLength, Charsets.ISO_8859_1)
            val length = if (version == 4) syncsafe(frame, idLength, idLength) else plainInt(frame, idLength, idLength)
            if (length <= 0 || length > end - position - headerSize) break
            val frameFlags = if (version == 2) 0 else frame[9].toInt() and 255
            val unsupported = if (version == 3) frameFlags and 0xE0 != 0 else version == 4 && frameFlags and 0x4D != 0
            if ((id == "USLT" || id == "ULT") && !unsupported && length <= MAX_FRAME_BYTES) {
                var body = readAt(position + headerSize, length.toInt())
                if (body.size == length.toInt()) {
                    if (version == 4 && frameFlags and 2 != 0) body = removeUnsynchronisation(body)
                    decodeUslt(body)?.let(candidates::add)
                }
            }
            position += headerSize + length
        }
        return best(candidates)
    }

    private fun removeUnsynchronisation(bytes: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i++]
            out.write(b.toInt())
            if (b == 0xFF.toByte() && i < bytes.size && bytes[i] == 0.toByte()) i++
        }
        return out.toByteArray()
    }

    /** USLT body: encoding, 3-byte language, descriptor ended by a terminator, then the text. */
    internal fun decodeUslt(body: ByteArray): String? {
        if (body.size < 5) return null
        val encoding = body[0].toInt()
        val charset: Charset = when (encoding) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        val start = 4
        val textStart: Int
        if (encoding == 0 || encoding == 3) {
            val end = (start until body.size).firstOrNull { body[it] == 0.toByte() } ?: return null
            textStart = end + 1
        } else {
            var k = start
            while (k + 1 < body.size && !(body[k] == 0.toByte() && body[k + 1] == 0.toByte())) k += 2
            if (k + 1 >= body.size) return null
            textStart = k + 2
        }
        if (textStart > body.size) return null
        return clean(String(body, textStart, body.size - textStart, charset))
    }

    // ---- FLAC Vorbis comments ----

    private fun fromFlac(readAt: (Long, Int) -> ByteArray): String? {
        var position = 4L
        repeat(64) {
            val header = readAt(position, 4)
            if (header.size != 4) return null
            val last = header[0].toInt() and 0x80 != 0
            val type = header[0].toInt() and 0x7F
            val length = plainInt(header, 1, 3).toInt()
            if (type == 4) {
                if (length !in 8..MAX_COMMENT_BYTES) return null
                val body = readAt(position + 4, length)
                return if (body.size == length) best(vorbisLyrics(body)) else null
            }
            if (last) return null
            position += 4L + length
        }
        return null
    }

    private fun littleEndianInt(bytes: ByteArray, offset: Int): Long {
        if (offset < 0 || offset + 4 > bytes.size) return -1
        return (bytes[offset].toLong() and 255) or ((bytes[offset + 1].toLong() and 255) shl 8) or
            ((bytes[offset + 2].toLong() and 255) shl 16) or ((bytes[offset + 3].toLong() and 255) shl 24)
    }

    private fun vorbisLyrics(body: ByteArray): List<String> {
        val vendor = littleEndianInt(body, 0)
        if (vendor < 0 || vendor > body.size) return emptyList()
        var position = 4 + vendor.toInt()
        val count = littleEndianInt(body, position)
        position += 4
        if (count < 0) return emptyList()
        val found = mutableListOf<String>()
        var index = 0L
        while (index++ < count && index <= 4096) {
            val length = littleEndianInt(body, position)
            position += 4
            if (length < 0 || position + length > body.size) break
            val entry = String(body, position, length.toInt(), Charsets.UTF_8)
            position += length.toInt()
            val equals = entry.indexOf('=')
            if (equals > 0 && entry.substring(0, equals).uppercase() in flacKeys) clean(entry.substring(equals + 1))?.let(found::add)
        }
        return found
    }
}
