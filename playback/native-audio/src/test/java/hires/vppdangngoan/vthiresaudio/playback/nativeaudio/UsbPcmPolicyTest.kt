package hires.vppdangngoan.vthiresaudio.playback.nativeaudio

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UsbPcmPolicyTest {
    private fun pcm(encoding: Int, rate: Int = 96_000, channels: Int = 2) = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_RAW).setSampleRate(rate).setChannelCount(channels)
        .setPcmEncoding(encoding).build()

    @Test fun rejectsDecoderTruncationEvenWhenSampleRateMatches() {
        assertTrue(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_24BIT), pcm(C.ENCODING_PCM_16BIT))!!.contains("24-bit → 16-bit"))
    }
    @Test fun floatPreserves24BitsButCannotRepresentAll32BitIntegers() {
        assertNull(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_24BIT), pcm(C.ENCODING_PCM_FLOAT)))
        assertNotNull(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_32BIT), pcm(C.ENCODING_PCM_FLOAT)))
    }
    @Test fun losslessContainerExpansionIsAllowed() {
        assertNull(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_16BIT), pcm(C.ENCODING_PCM_32BIT)))
    }
    @Test fun rejectsRateAndChannelConversions() {
        assertNotNull(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_16BIT, 44_100), pcm(C.ENCODING_PCM_16BIT)))
        assertNotNull(UsbPcmPolicy.sourceMismatch(pcm(C.ENCODING_PCM_16BIT, channels = 1), pcm(C.ENCODING_PCM_16BIT)))
    }
    @Test fun missingMetadataIsNeverAssumedToMean16Bit() {
        assertNotNull(UsbPcmPolicy.sourceMismatch(null, pcm(C.ENCODING_PCM_16BIT)))
        val unknown = pcm(C.ENCODING_PCM_16BIT).buildUpon().setPcmEncoding(Format.NO_VALUE).build()
        assertNotNull(UsbPcmPolicy.sourceMismatch(unknown, pcm(C.ENCODING_PCM_16BIT)))
    }
    @Test fun readsFlacStreamInfoBitDepthAndRejects16BitDecoder() {
        val streamInfo = ByteArray(42)
        "fLaC".toByteArray().copyInto(streamInfo)
        streamInfo[21] = ((24 - 1) shl 4).toByte()
        streamInfo[20] = 1 // high bit of bits-per-sample field
        val source = pcm(C.ENCODING_PCM_16BIT).buildUpon().setSampleMimeType(MimeTypes.AUDIO_FLAC)
            .setPcmEncoding(Format.NO_VALUE).setInitializationData(listOf(streamInfo)).build()
        assertEquals(24, UsbPcmPolicy.sourceBits(source))
        assertNotNull(UsbPcmPolicy.sourceMismatch(source, pcm(C.ENCODING_PCM_16BIT)))
    }
    @Test fun truncatedFlacHeaderRemainsUnknown() {
        val source = pcm(C.ENCODING_PCM_16BIT).buildUpon().setSampleMimeType(MimeTypes.AUDIO_FLAC)
            .setPcmEncoding(Format.NO_VALUE).setInitializationData(listOf(byteArrayOf(1, 2, 3))).build()
        assertEquals(0, UsbPcmPolicy.sourceBits(source))
    }
    @Test fun media3HighResolutionEncodingsAreTranslatedToAndroidEncodings() {
        assertEquals(android.media.AudioFormat.ENCODING_PCM_24BIT_PACKED, UsbPcmPolicy.platformEncoding(C.ENCODING_PCM_24BIT))
        assertEquals(android.media.AudioFormat.ENCODING_PCM_32BIT, UsbPcmPolicy.platformEncoding(C.ENCODING_PCM_32BIT))
        assertEquals(android.media.AudioFormat.ENCODING_INVALID, UsbPcmPolicy.platformEncoding(C.ENCODING_PCM_24BIT_BIG_ENDIAN))
    }
}
