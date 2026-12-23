package hires.vppdangngoan.vthiresaudio.source.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScannedTitleTest {
    @Test fun untaggedFileUsesItsNameWithoutExtension() {
        assertEquals("Tình khúc 01", scannedTitle(null, "Tình khúc 01.flac"))
        assertEquals("Mr. Blue", scannedTitle("  ", "Mr. Blue.mp3"))
        assertEquals("Tagged", scannedTitle("Tagged", "file.mp3"))
    }

    @Test fun titlesWrittenByTheOldScannerAreRecognised() {
        assertTrue(isDocumentPathTitle("primary:Music/CD1/song.flac", "song.flac"))
        assertTrue(isDocumentPathTitle("1A2B-3C4D:song.mp3", "song.mp3"))
        assertFalse(isDocumentPathTitle("Symphony No. 5: Allegro", "song.flac"))
        assertFalse(isDocumentPathTitle("song", "song.flac"))
        assertFalse(isDocumentPathTitle("song.flac", "song.flac"))
    }
}
