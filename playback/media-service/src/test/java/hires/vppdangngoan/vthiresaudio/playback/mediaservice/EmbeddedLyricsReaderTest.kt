package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.common.EmbeddedLyricsReader
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedLyricsReaderTest {
    private fun read(data: ByteArray) = EmbeddedLyricsReader.read { offset, count ->
        if (offset >= data.size) ByteArray(0) else data.copyOfRange(offset.toInt(), minOf(data.size.toLong(), offset + count).toInt())
    }

    private fun syncsafe(value: Int) = byteArrayOf(((value shr 21) and 0x7F).toByte(), ((value shr 14) and 0x7F).toByte(), ((value shr 7) and 0x7F).toByte(), (value and 0x7F).toByte())
    private fun bigEndian(value: Int) = byteArrayOf((value shr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())

    private fun frame(version: Int, id: String, body: ByteArray, flags: Int = 0): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        out.write(if (version == 4) syncsafe(body.size) else bigEndian(body.size))
        out.write(byteArrayOf((flags shr 8).toByte(), flags.toByte()))
        out.write(body)
        return out.toByteArray()
    }

    private fun tag(version: Int, vararg frames: ByteArray, flags: Int = 0): ByteArray {
        val body = ByteArrayOutputStream().also { out -> frames.forEach { out.write(it) } }.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(version.toByte(), 0, flags.toByte()) + syncsafe(body.size) + body + ByteArray(32)
    }

    private fun uslt(encoding: Int, text: String, descriptor: String = "", charset: java.nio.charset.Charset = Charsets.UTF_8): ByteArray {
        val terminator = if (encoding == 1 || encoding == 2) byteArrayOf(0, 0) else byteArrayOf(0)
        return byteArrayOf(encoding.toByte()) + "eng".toByteArray() + descriptor.toByteArray(charset) + terminator + text.toByteArray(charset)
    }

    @Test fun readsLatin1UsltFromId3v23() {
        val data = tag(3, frame(3, "TIT2", byteArrayOf(0) + "Song".toByteArray()), frame(3, "USLT", uslt(0, "Line one\r\nLine two", charset = Charsets.ISO_8859_1)))
        assertEquals("Line one\nLine two", read(data))
    }

    @Test fun readsUtf8UsltWithDescriptorFromId3v24() {
        val text = "Lời bài hát\nĐặng Thái Sơn"
        val data = tag(4, frame(4, "USLT", uslt(3, text, descriptor = "lyrics")))
        assertEquals(text, read(data))
    }

    @Test fun readsUtf16UsltWithBomAndDoubleNullDescriptor() {
        val text = "[00:01.00]Xin chào"
        val body = byteArrayOf(1) + "eng".toByteArray() + byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "d".toByteArray(Charsets.UTF_16LE) + byteArrayOf(0, 0) +
            byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals(text, read(tag(3, frame(3, "USLT", body))))
    }

    @Test fun prefersTheTimeSyncedFrameWhenThereAreSeveral() {
        val data = tag(3, frame(3, "USLT", uslt(0, "plain words", charset = Charsets.ISO_8859_1)), frame(3, "USLT", uslt(0, "[00:01.00]synced words", charset = Charsets.ISO_8859_1)))
        assertEquals("[00:01.00]synced words", read(data))
        assertTrue(EmbeddedLyricsReader.isSynced("[00:01.00]synced words"))
        assertFalse(EmbeddedLyricsReader.isSynced("plain words"))
    }

    @Test fun id3v22UsesTheThreeLetterFrameName() {
        val body = uslt(0, "old style", charset = Charsets.ISO_8859_1)
        val frame22 = "ULT".toByteArray() + byteArrayOf((body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body
        val data = "ID3".toByteArray() + byteArrayOf(2, 0, 0) + syncsafe(frame22.size) + frame22 + ByteArray(16)
        assertEquals("old style", read(data))
    }

    @Test fun noLyricsFrameMeansNull() {
        assertNull(read(tag(3, frame(3, "TIT2", byteArrayOf(0) + "Song".toByteArray()))))
    }

    @Test fun tagWideUnsynchronisationAndBrokenFramesAreRejectedNotGuessed() {
        assertNull(read(tag(3, frame(3, "USLT", uslt(0, "x", charset = Charsets.ISO_8859_1)), flags = 0x80)))
        // A frame that claims more bytes than the tag holds ends the scan.
        val lying = "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncsafe(20) + "USLT".toByteArray() + bigEndian(5000) + byteArrayOf(0, 0) + ByteArray(20)
        assertNull(read(lying))
    }

    @Test fun anUnknownEncodingByteIsIgnored() {
        assertNull(read(tag(3, frame(3, "USLT", byteArrayOf(9) + "eng".toByteArray() + byteArrayOf(0) + "text".toByteArray()))))
    }

    // ---- FLAC ----

    private fun le32(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte())

    private fun flac(vararg comments: String, withStreamInfo: Boolean = true): ByteArray {
        val vendor = "test".toByteArray()
        val entries = comments.map { it.toByteArray(Charsets.UTF_8) }
        val body = ByteArrayOutputStream()
        body.write(le32(vendor.size)); body.write(vendor); body.write(le32(entries.size))
        entries.forEach { body.write(le32(it.size)); body.write(it) }
        val comment = body.toByteArray()
        fun block(type: Int, last: Boolean, payload: ByteArray) =
            byteArrayOf((type or if (last) 0x80 else 0).toByte(), (payload.size shr 16).toByte(), (payload.size shr 8).toByte(), payload.size.toByte()) + payload
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray())
        if (withStreamInfo) out.write(block(0, false, ByteArray(34)))
        out.write(block(4, true, comment))
        return out.toByteArray()
    }

    @Test fun readsFlacVorbisCommentLyricsInUtf8() {
        val text = "Dòng một\nDòng hai"
        assertEquals(text, read(flac("TITLE=Song", "LYRICS=$text", "ARTIST=x")))
    }

    @Test fun flacKeysAreCaseInsensitiveAndSyncedWins() {
        val data = flac("unsyncedlyrics=plain text", "SYNCEDLYRICS=[00:02.00]synced text")
        assertEquals("[00:02.00]synced text", read(data))
    }

    @Test fun flacWithoutLyricsOrWithBadCommentsIsNull() {
        assertNull(read(flac("TITLE=Song")))
        val broken = flac("LYRICS=abc")
        broken[broken.size - 6] = 0x7F // corrupt an entry length
        assertNull(read(broken))
    }

    @Test fun otherFormatsAndEmptyInputAreNull() {
        assertNull(read(ByteArray(0)))
        assertNull(read("OggS".toByteArray() + ByteArray(64)))
        assertNull(read(ByteArray(64) { 0x41 }))
    }
}
