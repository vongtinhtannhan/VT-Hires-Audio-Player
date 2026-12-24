package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import hires.vppdangngoan.vthiresaudio.core.common.ThemeMode
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class ThemeModeTest {
    private val prefs get() = (RuntimeEnvironment.getApplication() as Context).getSharedPreferences("theme_test", Context.MODE_PRIVATE)

    @Test fun theChoiceMadeBeforeThisVersionIsKept() {
        prefs.edit().clear().commit()
        assertEquals("the app has always started dark", ThemeMode.DARK, ThemeMode.read(prefs))
        prefs.edit().putBoolean("dark_theme", false).commit()
        assertEquals(ThemeMode.LIGHT, ThemeMode.read(prefs))
    }

    @Test fun systemFollowsThePhoneAndTheOthersDoNot() {
        assertTrue(ThemeMode.SYSTEM.isDark(systemDark = true))
        assertFalse(ThemeMode.SYSTEM.isDark(systemDark = false))
        assertTrue(ThemeMode.DARK.isDark(systemDark = false))
        assertFalse(ThemeMode.LIGHT.isDark(systemDark = true))
    }

    @Test fun writingKeepsTheOldKeyUsable() {
        prefs.edit().clear().commit()
        ThemeMode.LIGHT.write(prefs)
        assertEquals(ThemeMode.LIGHT, ThemeMode.read(prefs))
        assertFalse(prefs.getBoolean("dark_theme", true))
        ThemeMode.SYSTEM.write(prefs)
        assertEquals(ThemeMode.SYSTEM, ThemeMode.read(prefs))
    }
}
