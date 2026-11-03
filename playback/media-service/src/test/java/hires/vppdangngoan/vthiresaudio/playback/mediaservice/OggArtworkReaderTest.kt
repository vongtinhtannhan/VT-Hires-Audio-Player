package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.common.OggArtworkReader
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class OggArtworkReaderTest {
    @Test fun onlyCompleteCommentsWithoutPictureTagsConfirmAbsence() {
        var absent = false
        assertNull(OggArtworkReader.read(ogg("OpusHead".toByteArray(), tags("TITLE=No cover")).inputStream(),
            onConfirmedAbsent = { absent = true }) { Base64.getDecoder().decode(it) })
        assertTrue(absent)
        for (bytes in listOf(
            ogg("OpusHead".toByteArray(), tags("COVERART=%%%%")),
            ogg("OpusHead".toByteArray(), tags("TITLE=No cover")).dropLast(1).toByteArray(),
        )) {
            absent = false
            assertNull(OggArtworkReader.read(bytes.inputStream(), onConfirmedAbsent = { absent = true }) { Base64.getDecoder().decode(it) })
            assertFalse(absent)
        }
    }

    private fun le(value: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(value).array()
    private fun be(value: Int) = ByteBuffer.allocate(4).putInt(value).array()
    private fun tags(vararg comments: String, vorbis: Boolean = false): ByteArray =
        (if (vorbis) byteArrayOf(3) + "vorbis".toByteArray() else "OpusTags".toByteArray()) +
            le(1) + byteArrayOf(86) + le(comments.size) + comments.fold(byteArrayOf()) { result, comment ->
                val bytes = comment.toByteArray(); result + le(bytes.size) + bytes
            }
    private fun ogg(vararg packets: ByteArray): ByteArray {
        val output = ByteArrayOutputStream(); var sequence = 0
        for (packet in packets) {
            val sizes = MutableList(packet.size / 255) { 255 }.apply { add(packet.size % 255) }
            var offset = 0
            for ((page, laces) in sizes.chunked(255).withIndex()) {
                val header = ByteArray(27)
                "OggS".toByteArray().copyInto(header); header[5] = if (page > 0) 1 else 0
                le(123).copyInto(header, 14); le(sequence++).copyInto(header, 18); header[26] = laces.size.toByte()
                output.write(header); output.write(laces.map { it.toByte() }.toByteArray())
                val length = laces.sum(); output.write(packet, offset, length); offset += length
            }
        }
        return output.toByteArray()
    }
    private fun read(bytes: ByteArray) = OggArtworkReader.read(bytes.inputStream()) { Base64.getDecoder().decode(it) }
    private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun picture(type: Int, bytes: ByteArray) = be(type) + be(10) + "image/jpeg".toByteArray() + be(0) + be(600) + be(600) + be(24) + be(0) + be(bytes.size) + bytes

    @Test fun legacyCoverAcrossOggPageBoundaryIsComplete() {
        val art = ByteArray(90_000) { (it % 251).toByte() }
        assertArrayEquals(art, read(ogg("OpusHead".toByteArray(), tags("COVERARTMIME=image/jpeg", "COVERART=${b64(art)}"))))
    }
    @Test fun modernFlacPictureBlockPrefersFrontCover() {
        val front = byteArrayOf(1,2,3,4)
        assertArrayEquals(front, read(ogg("OpusHead".toByteArray(), tags("METADATA_BLOCK_PICTURE=${b64(picture(4, byteArrayOf(9)))}", "METADATA_BLOCK_PICTURE=${b64(picture(3, front))}"))))
    }
    @Test fun supportsVorbisAndCaseInsensitiveLegacyTags() {
        val art = byteArrayOf(7,8,9)
        assertArrayEquals(art, read(ogg(byteArrayOf(1) + "vorbis".toByteArray(), tags("coverart=${b64(art)}", vorbis = true))))
    }
    @Test fun malformedPictureDoesNotHideLaterValidCover() {
        val art = byteArrayOf(4,5)
        assertArrayEquals(art, read(ogg("OpusHead".toByteArray(), tags("METADATA_BLOCK_PICTURE=%%%%", "COVERART=${b64(art)}"))))
    }
    @Test fun noPictureStopsAtCommentsWithoutReadingAudio() {
        val header = ogg("OpusHead".toByteArray(), tags("TITLE=Without cover"))
        val input = object : java.io.InputStream() {
            var pos = 0
            override fun read(): Int { check(pos < header.size) { "Read into audio body" }; return header[pos++].toInt() and 255 }
        }
        assertNull(OggArtworkReader.read(input) { Base64.getDecoder().decode(it) })
    }
    @Test fun truncatedAndNonOggInputAreRejected() {
        assertNull(read(ogg("OpusHead".toByteArray(), tags("COVERART=AQID")).dropLast(1).toByteArray()))
        assertNull(read(ByteArray(100)))
    }
    @Test fun maliciousCommentLengthsAndPageGapsAreRejected() {
        assertNull(read(ogg("OpusHead".toByteArray(), "OpusTags".toByteArray() + le(Int.MAX_VALUE))))
        val bytes = ogg("OpusHead".toByteArray(), tags("COVERART=AQID"))
        val second = 27 + 1 + 8
        le(77).copyInto(bytes, second + 18)
        assertNull(read(bytes))
    }
}
