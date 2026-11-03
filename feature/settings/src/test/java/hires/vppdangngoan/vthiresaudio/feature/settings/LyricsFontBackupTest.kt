package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class LyricsFontBackupTest {
    @Test fun expandedAndFloatingStylesRoundTripWithoutEnablingOverlay() {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE)
        prefs.edit().putInt("fullscreen_font_size", 120).putInt("floating_font_size", 120)
            .putInt("floating_background_transparency", 100).putString("floating_text_color", "#12AB34")
            .putBoolean("floating_enabled", true).commit()
        val exported = BackupSettings.export(context)
        assertFalse(exported.getJSONObject("lyrics_preferences").has("floating_enabled"))
        BackupSettings.validate(exported)
        prefs.edit().clear().commit()
        BackupSettings.restore(context, exported)
        assertEquals(120, prefs.getInt("fullscreen_font_size", 0))
        assertEquals(120, prefs.getInt("floating_font_size", 0))
        assertEquals(100, prefs.getInt("floating_background_transparency", -1))
        assertEquals("#12AB34", prefs.getString("floating_text_color", null))
        assertFalse(prefs.getBoolean("floating_enabled", false))
    }

    @Test fun invalidFloatingValuesAreRejected() {
        listOf("floating_font_size" to 121, "floating_background_transparency" to -1, "floating_text_color" to "bad").forEach { (key, value) ->
            try {
                BackupSettings.validate(JSONObject().put("lyrics_preferences", JSONObject().put(key, value)))
                fail("Invalid $key must be rejected")
            } catch (_: IllegalArgumentException) { }
        }
    }
    @Test fun fontSettingsRoundTripWithoutUnrelatedLyricPreferences() {
        val context: Context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE)
        prefs.edit().putString("fullscreen_font_family", "serif").putInt("fullscreen_font_size", 60)
            .putBoolean("fullscreen_font_bold", false).putString("unrelated", "keep").commit()
        val exported = BackupSettings.export(context)
        assertFalse(exported.getJSONObject("lyrics_preferences").has("unrelated"))
        BackupSettings.validate(exported)
        prefs.edit().remove("fullscreen_font_family").remove("fullscreen_font_size").remove("fullscreen_font_bold").commit()
        BackupSettings.restore(context, exported)
        assertEquals("serif", prefs.getString("fullscreen_font_family", null))
        assertEquals(60, prefs.getInt("fullscreen_font_size", 0))
        assertFalse(prefs.getBoolean("fullscreen_font_bold", true))
        assertEquals("keep", prefs.getString("unrelated", null))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBackupFontSizeIsRejected() {
        BackupSettings.validate(JSONObject().put("lyrics_preferences", JSONObject().put("fullscreen_font_size", 1000)))
    }
}
