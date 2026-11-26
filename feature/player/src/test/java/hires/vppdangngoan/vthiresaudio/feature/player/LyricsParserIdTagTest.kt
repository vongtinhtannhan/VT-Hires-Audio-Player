package hires.vppdangngoan.vthiresaudio.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsParserIdTagTest {
    @Test fun idTagsAreNotLyrics() {
        val lines = LyricsParser.parse("[ar:Singer]\n[ti:Title]\n[al:Album]\n[by:me]\n[00:01.00]Hello")
        assertEquals(listOf("Hello"), lines.map { it.text })
    }

    @Test fun positiveOffsetShowsLyricsSooner() {
        val lines = LyricsParser.parse("[offset:+500]\n[00:02.00]Line")
        assertEquals(1_500L, lines.single().timeMs)
        // The user's own offset still adds on top.
        assertEquals(1_700L, LyricsParser.parse("[offset:500]\n[00:02.00]Line", 200).single().timeMs)
    }

    @Test fun repeatedLineShiftsItsWordTimes() {
        val lines = LyricsParser.parse("[00:10.00][01:00.00]<00:10.00>Hel<00:10.50>lo")
        val second = lines.last()
        assertEquals(60_000L, second.timeMs)
        assertEquals(listOf(60_000L, 60_500L), second.words?.map { it.startMs })
    }

    @Test fun plainLyricsKeepNonTagBrackets() {
        assertTrue(LyricsParser.isIdTag("[ar:Someone]"))
        assertEquals(listOf("[Chorus] la la"), LyricsParser.parse("[Chorus] la la").map { it.text })
    }
}
