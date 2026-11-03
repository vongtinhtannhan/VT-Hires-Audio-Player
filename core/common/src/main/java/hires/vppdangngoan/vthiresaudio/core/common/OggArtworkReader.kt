package hires.vppdangngoan.vthiresaudio.core.common

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.InputStream
import java.io.IOException

/** Bounded reader for Opus/Vorbis comment packets, including multi-page images. */
object OggArtworkReader {
    private const val MAX_BYTES = 32 * 1024 * 1024

    fun read(input: InputStream, onConfirmedAbsent: () -> Unit = {}, decodeBase64: (ByteArray) -> ByteArray): ByteArray? = try {
        readPackets(DataInputStream(input), decodeBase64, onConfirmedAbsent)
    } catch (_: IOException) { null } catch (_: IllegalArgumentException) { null }

    private fun readPackets(input: DataInputStream, decode: (ByteArray) -> ByteArray, onConfirmedAbsent: () -> Unit): ByteArray? {
        val packet = ByteArrayOutputStream()
        var consumed = 0L
        var stream: Long? = null
        var previousSequence: Long? = null
        while (consumed < MAX_BYTES) {
            val header = ByteArray(27); input.readFully(header)
            if (!header.copyOfRange(0, 4).contentEquals("OggS".toByteArray()) || header[4].toInt() != 0) return null
            val serial = number(header, 14, false)
            val sequence = number(header, 18, false)
            if (stream != null && stream != serial) return null
            if (previousSequence != null && sequence != (previousSequence + 1) % 0x1_0000_0000L) return null
            stream = serial; previousSequence = sequence
            val continued = header[5].toInt() and 1 != 0
            if (continued != (packet.size() > 0)) return null
            val laces = ByteArray(header[26].toInt() and 255); input.readFully(laces)
            consumed += 27 + laces.size
            for (lace in laces) {
                val size = lace.toInt() and 255
                consumed += size
                if (consumed > MAX_BYTES || packet.size().toLong() + size > MAX_BYTES) return null
                val segment = ByteArray(size); input.readFully(segment); packet.write(segment)
                if (size < 255) {
                    val bytes = packet.toByteArray(); packet.reset()
                    when {
                        bytes.startsWith("OpusTags".toByteArray()) -> return comments(bytes, 8, decode, onConfirmedAbsent)
                        bytes.startsWith(byteArrayOf(3) + "vorbis".toByteArray()) -> return comments(bytes, 7, decode, onConfirmedAbsent)
                        bytes.startsWith("OpusHead".toByteArray()) -> Unit
                        bytes.startsWith(byteArrayOf(1) + "vorbis".toByteArray()) -> Unit
                        else -> return null // Do not scan the audio body looking for tags.
                    }
                }
            }
        }
        return null
    }

    private fun comments(bytes: ByteArray, start: Int, decode: (ByteArray) -> ByteArray, onConfirmedAbsent: () -> Unit): ByteArray? {
        var position = start
        fun value(): ByteArray {
            val length = number(bytes, position, false); position += 4
            require(length <= bytes.size.toLong() - position)
            return bytes.copyOfRange(position, position + length.toInt()).also { position += length.toInt() }
        }
        value() // Vendor string.
        val count = number(bytes, position, false); position += 4
        require(count <= (bytes.size - position) / 4)
        var fallback: ByteArray? = null
        var artworkTagPresent = false
        repeat(count.toInt()) {
            val comment = value(); val equals = comment.indexOf('='.code.toByte())
            if (equals > 0) {
                val key = String(comment, 0, equals, Charsets.US_ASCII)
                if (key.equals("COVERART", true) || key.equals("METADATA_BLOCK_PICTURE", true)) {
                    artworkTagPresent = true
                    val decoded = runCatching { decode(comment.copyOfRange(equals + 1, comment.size)) }.getOrNull()
                    if (decoded != null && decoded.isNotEmpty() && decoded.size <= MAX_BYTES) {
                        if (key.equals("COVERART", true)) {
                            if (fallback == null) fallback = decoded
                        } else {
                            val picture = runCatching { picture(decoded) }.getOrNull()
                            if (picture != null) {
                                if (number(decoded, 0, true) == 3L) return picture
                                if (fallback == null) fallback = picture
                            }
                        }
                    }
                }
            }
        }
        if (fallback == null && !artworkTagPresent) onConfirmedAbsent()
        return fallback
    }

    private fun picture(bytes: ByteArray): ByteArray {
        var pos = 4
        val mimeLength = number(bytes, pos, true); pos += 4
        require(mimeLength <= bytes.size.toLong() - pos)
        val mime = String(bytes, pos, mimeLength.toInt(), Charsets.US_ASCII); pos += mimeLength.toInt()
        require(mime != "-->") // A picture URL is not embedded image data.
        val descriptionLength = number(bytes, pos, true); pos += 4
        require(descriptionLength <= bytes.size.toLong() - pos)
        pos += descriptionLength.toInt() + 16 // Width, height, depth, palette count.
        val length = number(bytes, pos, true); pos += 4
        require(length > 0 && length <= bytes.size.toLong() - pos)
        return bytes.copyOfRange(pos, pos + length.toInt())
    }

    private fun number(bytes: ByteArray, offset: Int, bigEndian: Boolean): Long {
        require(offset >= 0 && offset.toLong() + 4 <= bytes.size)
        var result = 0L
        for (i in 0..3) result = result or ((bytes[offset + i].toLong() and 255) shl (8 * if (bigEndian) 3 - i else i))
        return result
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean = size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
}
