package hires.vppdangngoan.vthiresaudio.feature.library

import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryListRulesTest {
    private fun track(codec: String, category: String, bits: Int?, bitrate: Int?) =
        TrackEntity(sourceId = 1, uri = "x", title = "x", codec = codec, qualityCategory = category, bitDepth = bits, bitrate = bitrate)

    @Test fun hiResBadgeMatchesTheHiResFilter() {
        assertTrue(isHiRes(track("ALAC", "Hires", 24, 900)))
        assertTrue(isHiRes(track("FLAC", "Hires", 16, 1400)))
        assertFalse(isHiRes(track("FLAC", "Lossless", 16, 900)))
    }

    @Test fun everySourceTypeCanBeChosen() {
        assertEquals(listOf("all", "local", "navidrome", "smb", "webdav"), LibrarySources)
        assertEquals("WebDAV", sourceLabel(true, "webdav"))
    }

    @Test fun sourceMenuListsOnlySourcesInUse() {
        // Stored types are not all lower case, and two servers of one kind are one entry.
        assertEquals(listOf("all", "local", "navidrome", "webdav"), librarySourcesInUse(listOf("webdav", "NAVIDROME", "LOCAL", "webdav"), "all"))
        assertEquals(listOf("all"), librarySourcesInUse(emptyList(), "all"))
    }

    @Test fun selectedSourceStaysInTheMenuAfterItIsRemoved() {
        assertEquals(listOf("all", "local", "smb"), librarySourcesInUse(listOf("local"), "smb"))
    }
}
