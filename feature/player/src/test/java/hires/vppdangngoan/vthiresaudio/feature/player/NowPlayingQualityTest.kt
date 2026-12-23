package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingQualityTest {
    @Test fun badgeFollowsTheLibraryCategory() {
        assertEquals("HI-RES", nowPlayingQuality("Hires", aac128 = false))
        assertEquals("LOSSLESS", nowPlayingQuality("Lossless", aac128 = false))
        assertEquals("LOSSY", nowPlayingQuality("Lossy", aac128 = false))
        assertEquals("AAC 128K", nowPlayingQuality("Hires", aac128 = true))
    }

    @Test fun unknownQualityShowsNoClaim() {
        assertEquals(null, nowPlayingQuality("Unknown", aac128 = false))
        assertEquals(null, nowPlayingQuality(null, aac128 = false))
    }
}
