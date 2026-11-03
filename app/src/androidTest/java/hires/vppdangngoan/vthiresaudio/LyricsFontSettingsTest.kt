package hires.vppdangngoan.vthiresaudio

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import hires.vppdangngoan.vthiresaudio.feature.player.FullscreenLyricsFontPreferences as Fonts
import hires.vppdangngoan.vthiresaudio.feature.player.FullscreenLyricsTypography
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class LyricsFontSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var previous: Map<String, *> = emptyMap<String, Any>()

    @Before fun saveSettings() {
        previous = Fonts.preferences(compose.activity).all.toMap()
        Fonts.save(compose.activity, FullscreenLyricsTypography())
    }

    @After fun restoreSettings() {
        val editor = Fonts.preferences(compose.activity).edit()
        listOf(Fonts.FAMILY, Fonts.SIZE, Fonts.BOLD).forEach { key ->
            when (val value = previous[key]) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Boolean -> editor.putBoolean(key, value)
                else -> editor.remove(key)
            }
        }
        editor.commit()
    }

    private fun openSettings() {
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { LyricsFontSettings(true) } }
            }
        }
        compose.waitForIdle()
    }

    @Test fun selectionPersistsAcrossReopeningAndResetRestoresDefaults() {
        openSettings()
        compose.onNodeWithText("Có chân").performClick()
        compose.onNodeWithContentDescription("Cỡ chữ lyric toàn màn hình")
            .performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
        compose.onNodeWithText("Chữ đậm").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(FullscreenLyricsTypography("serif", 120, false), Fonts.read(Fonts.preferences(compose.activity)))
        }
        openSettings()
        compose.onNodeWithText("Cỡ chữ: 120 sp").performScrollTo().assertExists()
        compose.onNodeWithText("Khôi phục phông mặc định").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(FullscreenLyricsTypography(), Fonts.read(Fonts.preferences(compose.activity))) }
    }
}
