package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.audioQuality
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioQualityTest {
    @Test fun classifiesLosslessContainersAndActualResolution() {
        assertEquals("Hires", audioQuality("ALAC", 24, 96_000))
        assertEquals("Lossless", audioQuality("FLAC", 16, 44_100))
        assertEquals("Lossless", audioQuality("WAV", 16, 48_000))
        assertEquals("Lossy", audioQuality("MP3", 24, 96_000))
        assertEquals("Unknown", audioQuality(null, null, null))
    }
}
