package hires.vppdangngoan.vthiresaudio.source.local

import org.junit.Assert.*
import org.junit.Test

class NotMusicTest {
    @Test fun flaggedOrShortFilesAreNotMusic() {
        assertTrue(isNotMusic(flagged = true, durationMs = 240_000))
        assertTrue(isNotMusic(flagged = false, durationMs = 29_999))
        assertFalse(isNotMusic(flagged = false, durationMs = 30_000))
    }

    @Test fun anUnknownLengthIsNotTreatedAsShort() {
        assertFalse(isNotMusic(flagged = false, durationMs = null))
        assertFalse(isNotMusic(flagged = false, durationMs = 0))
    }

    @Test fun recordingFlagIsAskedOnlyWhereItExists() {
        assertFalse("is_recording" in notMusicColumns(30))
        assertTrue("is_recording" in notMusicColumns(31))
    }

    @Test fun sdCardFoldersDoNotMergeWithInternalOnes() {
        assertEquals("/Music/A", mediaStoreFolderPath("external_primary", "Music/A/"))
        assertEquals("/1234-abcd/Music/A", mediaStoreFolderPath("1234-abcd", "Music/A/"))
        assertEquals("/", mediaStoreFolderPath(null, "/"))
    }
}
