package hires.vppdangngoan.vthiresaudio.source.navidrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrclibMatchTest {
    private val client = OnlineLyricsClient()
    private val otherVersion = LyricsSearchResult(plainLyrics = "live", duration = 320.0)
    private val plainSameLength = LyricsSearchResult(plainLyrics = "plain", duration = 241.0)
    private val syncedSameLength = LyricsSearchResult(syncedLyrics = "[00:01.00]synced", duration = 238.5)

    @Test fun prefersSyncedResultOfTheSameLength() {
        assertEquals(syncedSameLength, client.bestMatch(listOf(otherVersion, plainSameLength, syncedSameLength), 240))
    }

    @Test fun sameLengthBeatsTheFirstResult() {
        assertEquals(plainSameLength, client.bestMatch(listOf(otherVersion, plainSameLength), 240))
    }

    @Test fun withoutLengthOrCloseMatchTheFirstResultIsKept() {
        assertEquals(otherVersion, client.bestMatch(listOf(otherVersion, plainSameLength), null))
        assertEquals(otherVersion, client.bestMatch(listOf(otherVersion), 100))
        assertNull(client.bestMatch(emptyList(), 240))
    }

    @Test fun withoutArtistOnlyTheSameLengthIsTaken() {
        assertNull(client.bestMatch(listOf(otherVersion), 240, requireLength = true))
        assertNull(client.bestMatch(listOf(otherVersion), null, requireLength = true))
        assertEquals(plainSameLength, client.bestMatch(listOf(otherVersion, plainSameLength), 240, requireLength = true))
    }
}
