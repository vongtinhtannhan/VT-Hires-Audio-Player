package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import org.json.JSONObject

/** Explicit allowlist: never export credentials or arbitrary preferences. */
internal object BackupSettings {
    private val keys = mapOf(
        "app_preferences" to mapOf("scan_performance" to "string", "dynamic_color" to "boolean", "skip_short_sounds" to "boolean", "theme_mode" to "string", "pure_black" to "boolean", "library_sort" to "string"),
        "player_prefs" to mapOf("equalizer_enabled" to "boolean", "equalizer_preset" to "string", "equalizer_gains" to "string", "silence_skipping_enabled" to "boolean", "replaygain_mode" to "string", "replaygain_untagged_db" to "int", "usb_hifi_enabled" to "boolean", "usb_hifi_strict" to "boolean", "navidrome_aac_128_enabled" to "boolean"),
        "lyrics_preferences" to mapOf("lyrics_provider_order" to "string", "lyrics_provider_disabled" to "string", "fullscreen_font_family" to "string", "fullscreen_font_size" to "int", "fullscreen_font_bold" to "boolean", "floating_font_size" to "int", "floating_background_transparency" to "int", "floating_text_color" to "string"),
        "smart_cache_preferences" to mapOf("enabled" to "boolean", "max_bytes" to "long"),
    )
    fun export(context: Context): JSONObject = JSONObject().apply {
        keys.forEach { (name, allowed) ->
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            put(name, JSONObject().apply { allowed.keys.forEach { key -> prefs.all[key]?.let { put(key, it) } } })
        }
    }
    fun validate(value: JSONObject?) {
        if (value == null) return
        keys.forEach { (name, allowed) -> value.optJSONObject(name)?.let { group ->
            allowed.forEach { (key, type) -> if (group.has(key)) when (type) {
                "boolean" -> require(group.get(key) is Boolean)
                "int" -> require(group.get(key) is Number && group.getDouble(key) % 1.0 == 0.0 && group.getLong(key) in when (key) { "floating_font_size" -> 12L..120L; "floating_background_transparency" -> 0L..100L; "replaygain_untagged_db" -> -24L..0L; else -> 24L..120L })
                "long" -> require(group.get(key) is Number && group.getLong(key) >= 0)
                else -> { require(group.get(key) is String); if (key == "lyrics_provider_order" || key == "lyrics_provider_disabled") require(group.getString(key).matches(Regex("[a-z,]{0,64}"))); if (key == "equalizer_gains") require(group.getString(key).matches(Regex("-?\\d+(\\.\\d+)?(,-?\\d+(\\.\\d+)?){9}"))); if (key == "replaygain_mode") require(group.getString(key) in setOf("off", "track", "album")); if (key == "floating_text_color") require(group.getString(key).matches(Regex("#[0-9a-fA-F]{6}"))) }
            } }
        } }
    }
    fun restore(context: Context, value: JSONObject?) {
        if (value == null) return
        keys.forEach { (name, allowed) -> value.optJSONObject(name)?.let { group ->
            val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
            allowed.forEach { (key, type) -> if (group.has(key)) when (type) {
                "boolean" -> editor.putBoolean(key, group.getBoolean(key))
                "int" -> editor.putInt(key, group.getInt(key))
                "long" -> editor.putLong(key, group.getLong(key))
                else -> editor.putString(key, group.getString(key))
            } }
            check(editor.commit()) { "Could not restore settings" }
        } }
    }
}
