package hires.vppdangngoan.vthiresaudio.feature.settings

import android.media.MediaMetadataRetriever
import hires.vppdangngoan.vthiresaudio.core.common.Id3TextReader
import org.junit.Assert.*
import org.junit.Test

class Id3TextReaderTest {
    private fun size(value: Int, sync: Boolean = false) = ByteArray(4) { i ->
        (value shr ((3 - i) * if (sync) 7 else 8) and if (sync) 127 else 255).toByte()
    }
    private fun tag(version: Int, payload: ByteArray) = "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + size(payload.size, true) + payload
    private fun frame(version: Int, encoding: Int, text: String): ByteArray {
        val charset = listOf(Charsets.ISO_8859_1, Charsets.UTF_16, Charsets.UTF_16BE, Charsets.UTF_8)[encoding]
        val bytes = byteArrayOf(encoding.toByte()) + text.toByteArray(charset)
        return "TPE1".toByteArray() + size(bytes.size, version == 4) + byteArrayOf(0, 0) + bytes
    }
    private fun read(bytes: ByteArray) = Id3TextReader.read { offset, count ->
        bytes.copyOfRange(offset.toInt().coerceAtMost(bytes.size), (offset + count).toInt().coerceAtMost(bytes.size))
    }[MediaMetadataRetriever.METADATA_KEY_ARTIST]

    @Test fun latin1MustNotBeGuessedAsCentralEuropeanText() {
        assertEquals("Hòa Minzy", read(tag(3, frame(3, 0, "Hòa Minzy"))))
    }

    @Test fun declaredUtf16Utf16BigEndianAndUtf8PreserveVietnamese() {
        for ((version, encoding) in listOf(3 to 1, 4 to 2, 4 to 3)) {
            assertEquals("Đặng Thái Sơn – Mỹ Tâm", read(tag(version, frame(version, encoding, "Đặng Thái Sơn – Mỹ Tâm"))))
        }
    }

    @Test fun artworkIsSkippedWithoutReadingItsPayload() {
        val artSize = 8 * 1024 * 1024
        val text = frame(4, 3, "Mỹ Tâm")
        val head = "ID3".toByteArray() + byteArrayOf(4, 0, 0) + size(10 + artSize + text.size, true) +
            "APIC".toByteArray() + size(artSize, true) + byteArrayOf(0, 0)
        var requested = 0
        val artist = Id3TextReader.read { offset, count ->
            requested += count
            when {
                offset < head.size -> head.copyOfRange(offset.toInt(), minOf(head.size, offset.toInt() + count))
                offset >= head.size + artSize -> text.copyOfRange((offset - head.size - artSize).toInt(), minOf(text.size, (offset - head.size - artSize).toInt() + count))
                else -> error("Artwork should not be downloaded")
            }
        }[MediaMetadataRetriever.METADATA_KEY_ARTIST]
        assertEquals("Mỹ Tâm", artist)
        assertTrue(requested < 1024)
    }

    @Test fun malformedAndTruncatedFramesFallBackWithoutInventingText() {
        assertNull(read(tag(4, "TPE1".toByteArray() + byteArrayOf(127, 127, 127, 127, 0, 0))))
        val invalidUtf8 = "TPE1".toByteArray() + size(3, true) + byteArrayOf(0, 0, 3, 0xC3.toByte(), 0x28)
        assertNull(read(tag(4, invalidUtf8)))
    }

    @Test fun dateAndNumericGenreKeepPlatformSemantics() {
        fun renamed(name: String, text: String) = frame(4, 3, text).also { name.toByteArray().copyInto(it) }
        val bytes = tag(4, renamed("TDRC", "2026-11-03") + renamed("TCON", "(13)"))
        val fields = Id3TextReader.read { offset, count -> bytes.copyOfRange(offset.toInt(), minOf(bytes.size, offset.toInt() + count)) }
        assertEquals("2026", fields[MediaMetadataRetriever.METADATA_KEY_YEAR])
        assertNull(fields[MediaMetadataRetriever.METADATA_KEY_GENRE])
    }
}
