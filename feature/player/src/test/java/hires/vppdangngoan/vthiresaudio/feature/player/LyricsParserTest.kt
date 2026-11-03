package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsParserTest {
    @Test fun parsesTimestampAndOffset() {
        val lines = LyricsParser.parse("[00:01.50]Hello\n[00:03]World", 500)
        assertEquals(2, lines.size)
        assertEquals(2000L, lines[0].timeMs)
        assertEquals("Hello", lines[0].text)
    }

    @Test fun currentLineUsesLatestTimestamp() {
        val lines = LyricsParser.parse("[00:01]A\n[00:02]B")
        assertEquals("A", LyricsParser.currentLine(lines, 1500)?.text)
        assertEquals("B", LyricsParser.currentLine(lines, 2500)?.text)
    }

    @Test fun shiftKeepsLinesAndClampsAtZero() {
        val shifted = shiftLrc("[00:01.50]Hello\n[00:03]World", -2.0)
        assertEquals("[00:00.00]Hello\n[00:01.00]World", shifted)
    }

    @Test fun shiftSupportsThreeDigitFraction() {
        assertEquals("[01:02.34]Line", shiftLrc("[01:02.345]Line", 0.0))
    }
}
