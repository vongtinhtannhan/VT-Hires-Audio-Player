package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import android.media.MediaMetadataRetriever as M
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Honor ID3's declared encoding; Android's charset guesser can turn Latin-1 ò into ň. */
object Id3TextReader {
    private val keys = mapOf(
        "TIT2" to M.METADATA_KEY_TITLE, "TT2" to M.METADATA_KEY_TITLE,
        "TPE1" to M.METADATA_KEY_ARTIST, "TP1" to M.METADATA_KEY_ARTIST,
        "TPE2" to M.METADATA_KEY_ALBUMARTIST, "TP2" to M.METADATA_KEY_ALBUMARTIST,
        "TALB" to M.METADATA_KEY_ALBUM, "TAL" to M.METADATA_KEY_ALBUM,
        "TYER" to M.METADATA_KEY_YEAR, "TYE" to M.METADATA_KEY_YEAR, "TDRC" to M.METADATA_KEY_YEAR,
        "TCON" to M.METADATA_KEY_GENRE, "TCO" to M.METADATA_KEY_GENRE,
        "TRCK" to M.METADATA_KEY_CD_TRACK_NUMBER, "TRK" to M.METADATA_KEY_CD_TRACK_NUMBER,
        "TPOS" to M.METADATA_KEY_DISC_NUMBER, "TPA" to M.METADATA_KEY_DISC_NUMBER,
    )

    fun read(context: Context, uri: Uri): Map<Int, String> = try {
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
        }.orEmpty()
    } catch (_: java.io.IOException) { emptyMap() }
      catch (_: SecurityException) { emptyMap() }

    /** Sparse reads skip artwork without allocating it. Text reads share a 1 MiB budget. */
    fun read(readAt: (Long, Int) -> ByteArray): Map<Int, String> {
        val result = mutableMapOf<Int, String>()
        val header = readAt(0, 10)
        if (header.size != 10 || String(header, 0, 3, Charsets.US_ASCII) != "ID3") return result
        val version = header[3].toInt()
        if (version !in 2..4 || (version == 2 && header[5].toInt() and 0x40 != 0)) return result
        // Older tag-wide unsynchronisation changes frame offsets; leave it to the native reader.
        if (version <= 3 && header[5].toInt() and 0x80 != 0) return result
        fun size(bytes: ByteArray, offset: Int, count: Int, sync: Boolean = false): Long {
            var value = 0L
            repeat(count) {
                val b = bytes[offset + it].toInt() and 255
                if (sync && b > 127) return -1
                value = (value shl if (sync) 7 else 8) or b.toLong()
            }
            return value
        }
        val tagSize = size(header, 6, 4, true)
        if (tagSize < 0) return result
        val end = 10L + tagSize
        var position = 10L
        if (version >= 3 && header[5].toInt() and 0x40 != 0) {
            val ext = readAt(position, 4)
            if (ext.size != 4) return result
            val length = size(ext, 0, 4, version == 4)
            if (length < 4) return result
            position += length + if (version == 3) 4 else 0
        }
        var budget = 1024 * 1024
        repeat(1024) {
            val headerSize = if (version == 2) 6 else 10
            if (position + headerSize > end) return result
            val frame = readAt(position, headerSize)
            if (frame.size != headerSize || frame[0] == 0.toByte()) return result
            val name = String(frame, 0, if (version == 2) 3 else 4, Charsets.US_ASCII)
            val length = size(frame, if (version == 2) 3 else 4, if (version == 2) 3 else 4, version == 4)
            if (length <= 0 || length > end - position - headerSize) return result
            val flags = if (version == 2) 0 else frame[9].toInt() and 255
            val unsupported = if (version == 3) flags and 0xE0 != 0 else flags and 0x4D != 0
            val key = keys[name]
            if (key != null && !unsupported && length <= 256 * 1024 && length <= budget) {
                var bytes = readAt(position + headerSize, length.toInt())
                budget -= length.toInt()
                if (bytes.size == length.toInt()) {
                    if (header[5].toInt() and 0x80 != 0 || version == 4 && flags and 2 != 0) {
                        val restored = java.io.ByteArrayOutputStream(bytes.size)
                        var i = 0
                        while (i < bytes.size) {
                            val b = bytes[i++]; restored.write(b.toInt())
                            if (b == 0xFF.toByte() && i < bytes.size && bytes[i] == 0.toByte()) i++
                        }
                        bytes = restored.toByteArray()
                    }
                    decode(bytes)?.let { text ->
                        // Keep native expansion of numeric ID3 genre references such as (13).
                        if (key != M.METADATA_KEY_GENRE || !text.matches(Regex("(?:\\(\\d+\\))+(?:.*)?|\\d+"))) {
                            result[key] = if (key == M.METADATA_KEY_YEAR) text.take(4) else text
                        }
                    }
                }
            }
            position += headerSize + length
        }
        return result
    }

    private fun decode(bytes: ByteArray): String? = runCatching {
        if (bytes.size <= 1) return null
        val charset = when (bytes[0].toInt()) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> return null
        }
        charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, 1, bytes.size - 1)).toString()
            .substringBefore('\u0000').trim().takeIf { it.isNotEmpty() }
    }.getOrNull()
}
