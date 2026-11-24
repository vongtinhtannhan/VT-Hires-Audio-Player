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

    @Test fun enhancedLrcKeepsWordTimesAndStripsTagsFromText() {
        val line = LyricsParser.parse("[00:01.00]<00:01.00>Hel<00:01.30>lo <00:01.80>world").single()
        assertEquals("Hello world", line.text)
        assertEquals(1000L, line.timeMs)
        assertEquals(listOf(LyricWord(1000, "Hel"), LyricWord(1300, "lo "), LyricWord(1800, "world")), line.words)
    }

    @Test fun offsetMovesWordTimesWithTheLine() {
        val line = LyricsParser.parse("[00:01.00]<00:01.00>A <00:02.00>B", 500).single()
        assertEquals(1500L, line.timeMs)
        assertEquals(listOf(1500L, 2500L), line.words!!.map { it.startMs })
    }

    @Test fun wordTagsWithoutLineStampStillTimeTheLine() {
        val line = LyricsParser.parse("<00:03.00>Solo <00:03.50>line").single()
        assertEquals(3000L, line.timeMs)
        assertEquals("Solo line", line.text)
    }

    @Test fun trailingEndMarkerAndLeadingTextAreHandled() {
        val line = LyricsParser.parse("[00:01.00]Oh <00:01.20>yeah<00:02.00>").single()
        assertEquals("Oh yeah", line.text)
        assertEquals(listOf("Oh ", "yeah"), line.words!!.map { it.text })
        assertEquals(listOf(1200L, 1200L), line.words!!.map { it.startMs })
    }

    @Test fun lineWithOnlyTagsIsDropped() {
        assertEquals(0, LyricsParser.parse("[00:01.00]<00:01.00><00:02.00>").size)
    }

    @Test fun plainLrcLinesHaveNoWords() {
        assertEquals(null, LyricsParser.parse("[00:01.00]Plain").single().words)
        assertEquals("a <3 b", LyricsParser.parse("[00:01.00]a <3 b").single().text)
    }

    @Test fun shiftMovesWordTagsAndKeepsTheirBrackets() {
        assertEquals("[00:03.00]<00:03.00>A <00:04.50>B", shiftLrc("[00:01.00]<00:01.00>A <00:02.50>B", 2.0))
    }

    @Test fun translationNeverSendsWordTagsToTheTranslator() = kotlinx.coroutines.runBlocking {
        val sent = mutableListOf<String>()
        val out = translateLyricsText("[00:01.00]<00:01.00>Hel<00:01.30>lo") { sent += it; it.uppercase() }
        assertEquals(listOf("Hello"), sent)
        assertEquals("[00:01.00]HELLO", out)
    }
}