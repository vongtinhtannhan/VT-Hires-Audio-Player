package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.audioQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioQualityTest {
    @Test fun containerExtensionDoesNotHideTheLosslessCodec() {
        val codec = hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel("m4a", "audio/alac")
        assertEquals("ALAC", codec)
        assertEquals("Hires", audioQuality(codec, 24, 96_000))
        assertEquals("M4A", hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel("m4a", "audio/mp4a-latm"))
        assertEquals("FLAC", hires.vppdangngoan.vthiresaudio.core.model.audioCodecLabel("flac", null))
    }

    @Test fun formatsWithoutAnExtractorAreNotScanned() {
        listOf("ape", "wma", "aiff", "aif", "dsf", "dff").forEach {
            assertEquals(false, it in hires.vppdangngoan.vthiresaudio.core.model.PLAYABLE_AUDIO_EXTENSIONS)
        }
    }

    @Test fun classifiesLosslessContainersAndActualResolution() {
        assertEquals("Hires", audioQuality("ALAC", 24, 96_000))
        assertEquals("Lossless", audioQuality("FLAC", 16, 44_100))
        assertEquals("Lossless", audioQuality("WAV", 16, 48_000))
        assertEquals("Lossy", audioQuality("MP3", 24, 96_000))
        assertEquals("Unknown", audioQuality(null, null, null))
    }
}
