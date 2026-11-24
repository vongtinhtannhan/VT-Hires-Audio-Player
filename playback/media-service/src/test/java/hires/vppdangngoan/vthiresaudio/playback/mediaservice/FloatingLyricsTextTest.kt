package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.*
import org.junit.Test

class FloatingLyricsTextTest {
    @Test fun multipleTimestampsAndSeekBackChooseCorrectLine() {
        val lines = FloatingLyricsText.parse("[ar:Artist]\n[00:01.5][01:02.030]Repeat\n[00:03]Next")
        assertEquals(3, lines.size)
        assertNull(FloatingLyricsText.display(lines, 1499))
        assertEquals("Repeat", FloatingLyricsText.display(lines, 1500))
        assertEquals("Next", FloatingLyricsText.display(lines, 3000))
        assertEquals("Repeat", FloatingLyricsText.display(lines, 62030))
        assertEquals("Next", FloatingLyricsText.display(lines, 4000))
    }
    @Test fun plainLyricsRemainScrollableTextAndEmptyHasNoLine() {
        assertEquals("One\nTwo", FloatingLyricsText.display(FloatingLyricsText.parse("One\n\nTwo"), 0))
        assertNull(FloatingLyricsText.display(FloatingLyricsText.parse(""), 5000))
    }
    @Test fun enhancedLrcWordTagsNeverShowAsText() {
        val lines = FloatingLyricsText.parse("[00:01.00]<00:01.00>Hel<00:01.30>lo <00:01.80>world")
        assertEquals("Hello world", FloatingLyricsText.display(lines, 1500))
    }
    @Test fun stylesClampSizeAndTransparencyAndRejectInvalidColors() {
        assertEquals(FloatingLyricsStyle(120, 100, "#FFFFFF"), FloatingLyricsStyle(999, 101, "invalid").normalized())
        assertEquals(FloatingLyricsStyle(12, 0, "#a1b2c3"), FloatingLyricsStyle(0, -1, "#a1b2c3").normalized())
    }
}
