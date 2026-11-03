package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import org.junit.Assert.*
import org.junit.Test

class FullscreenLyricsTypographyTest {
    @Test fun invalidPreferencesFallBackAndSizeIsBounded() {
        assertEquals(FullscreenLyricsTypography(), FullscreenLyricsTypography("unknown").normalized())
        assertEquals(24, FullscreenLyricsTypography(sizeSp = -1).normalized().sizeSp)
        assertEquals(120, FullscreenLyricsTypography(sizeSp = Int.MAX_VALUE).normalized().sizeSp)
    }

    @Test fun scalingPreservesHierarchyAndLineSpacing() {
        val base = TextStyle(fontSize = 40.sp, lineHeight = 46.sp, fontWeight = FontWeight.Medium)
        val font = FullscreenLyricsTypography("serif", 60)
        val active = font.style(base)
        assertEquals(60.sp, active.fontSize)
        assertEquals(69.sp, active.lineHeight)
        assertEquals(FontFamily.Serif, active.fontFamily)
        assertEquals(FontWeight.Bold, active.fontWeight)
        assertEquals(FontWeight.Normal, font.copy(bold = false).style(base).fontWeight)
        assertEquals(33.sp, font.style(base.copy(fontSize = 22.sp)).fontSize)
    }

    @Test fun monoAndBoldApplyToLyricsAndTranslation() {
        val font = FullscreenLyricsTypography("mono", bold = true)
        for (size in listOf(40, 22, 16)) {
            val style = font.style(TextStyle(fontSize = size.sp, lineHeight = (size + 4).sp))
            assertEquals(FontFamily.Monospace, style.fontFamily)
            assertEquals(FontWeight.Bold, style.fontWeight)
            assertEquals(size.sp, style.fontSize)
        }
    }
}
