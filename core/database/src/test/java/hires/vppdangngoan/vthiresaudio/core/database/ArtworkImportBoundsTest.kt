package hires.vppdangngoan.vthiresaudio.core.database

import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class ArtworkImportBoundsTest {
    @Test fun exactByteLimitIsAccepted() {
        val stream = CountingStream(ArtworkFileStore.MAX_IMPORT_BYTES.toLong())
        assertEquals(ArtworkFileStore.MAX_IMPORT_BYTES, ArtworkFileStore.readBoundedImport(stream).size)
    }

    @Test fun byteLimitIsEnforcedWithoutTrustingProviderSize() {
        val stream = CountingStream(Long.MAX_VALUE)
        try {
            ArtworkFileStore.readBoundedImport(stream)
            fail("Expected oversized image rejection")
        } catch (_: IllegalArgumentException) {
            assertEquals(ArtworkFileStore.MAX_IMPORT_BYTES.toLong() + 1, stream.consumed)
        }
    }

    @Test fun pixelLimitUsesLongArithmeticAndAcceptsBoundary() {
        ArtworkFileStore.validateImportDimensions(8000, 8000)
        for ((width, height) in listOf(8001 to 8000, Int.MAX_VALUE to Int.MAX_VALUE, 0 to 100)) {
            try {
                ArtworkFileStore.validateImportDimensions(width, height)
                fail("Expected invalid dimensions rejection")
            } catch (_: IllegalArgumentException) { }
        }
    }

    private class CountingStream(private val length: Long) : InputStream() {
        var consumed = 0L
        override fun read(): Int = if (consumed >= length) -1 else { consumed++; 0 }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
            if (consumed >= this.length) return -1
            val count = minOf(length.toLong(), this.length - consumed).toInt()
            bytes.fill(0, offset, offset + count)
            consumed += count
            return count
        }
    }
}
