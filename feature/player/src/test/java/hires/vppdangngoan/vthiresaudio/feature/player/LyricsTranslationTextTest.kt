package hires.vppdangngoan.vthiresaudio.feature.player

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LyricsTranslationTextTest {
    @Test fun translatesPlainTextAndPreservesMetadataAndTimestamps() = runBlocking {
        val translated = mutableListOf<String>()
        val result = translateLyricsText("[ar:Artist]\nHello\n\n[01:02.30][02:03.40]Hello\n[03:00.00]Goodbye") {
            translated += it; "translated:$it"
        }
        assertEquals(listOf("Hello", "Goodbye"), translated)
        assertEquals("[ar:Artist]\ntranslated:Hello\n\n[01:02.30][02:03.40]translated:Hello\n[03:00.00]translated:Goodbye", result)
    }
    @Test fun translationFailureIsNotReportedAsUnchangedSuccess() = runBlocking {
        try { translateLyricsText("Hello") { throw IllegalStateException("Model failed") }; fail("Failure swallowed") }
        catch (error: IllegalStateException) { assertEquals("Model failed", error.message) }
    }
}
