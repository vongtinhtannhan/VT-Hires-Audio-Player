package hires.vppdangngoan.vthiresaudio.feature.settings

import org.json.JSONArray
import org.json.JSONObject

/** Fully validated before restore is allowed to touch the database or preferences. */
internal data class BackupDocument(
    val settings: JSONObject,
    val favorites: List<String>,
    val lyrics: List<Lyric>,
    val translations: List<Translation>,
    val history: List<History>,
    val playlists: List<Playlist>,
    val exclusions: List<Exclusion> = emptyList(),
    val extraSettings: JSONObject? = null,
    val exclusionsPresent: Boolean = false,
    val lyricsOmitted: Boolean = false,
) {
    data class Exclusion(val sourceRoot: String, val kind: String, val key: String, val label: String)
    data class Lyric(val uri: String, val content: String)
    data class Translation(val uri: String, val language: String, val content: String)
    data class History(val uri: String, val playedAt: Long, val positionMs: Long, val completed: Boolean, val output: String?)
    data class Playlist(val name: String, val tracks: List<String>)

    companion object {
        fun parse(json: String): BackupDocument {
            require(json.length <= 16 * 1024 * 1024) { "Backup is too large" }
            val root = JSONObject(json)
            require(root.getString("format") == "vt-hires-user-data") { "Unsupported backup file" }
            require(root.getInt("version") == 1) { "Unsupported backup version" }
            val settings = root.getJSONObject("settings")
            listOf("darkTheme", "vietnamese", "visualMode", "showTranslation").forEach { settings.getBoolean(it) }
            listOf("translationLanguage", "navidromeServer", "navidromeUsername").forEach { settings.getString(it) }
            val extra = if (root.has("extraSettings")) root.getJSONObject("extraSettings") else null
            BackupSettings.validate(extra)
            return BackupDocument(
                settings,
                root.getJSONArray("favorites").strings(),
                root.getJSONArray("lyrics").objects { Lyric(it.requiredText("uri"), it.getString("content")) },
                root.getJSONArray("translations").objects {
                    Translation(it.requiredText("uri"), it.requiredText("language"), it.getString("content"))
                },
                root.getJSONArray("history").objects {
                    History(it.requiredText("uri"), it.getLong("playedAt").also { value -> require(value >= 0) },
                        it.getLong("positionMs").also { value -> require(value >= 0) }, it.getBoolean("completed"),
                        it.optString("outputDevice").takeIf { value -> value.isNotBlank() && value != "null" })
                },
                root.getJSONArray("playlists").objects { Playlist(it.requiredText("name"), it.getJSONArray("tracks").strings()) },
                (if (root.has("exclusions")) root.getJSONArray("exclusions") else null)?.objects {
                    val kind = it.requiredText("kind").also { value -> require(value == "track" || value == "folder") }
                    Exclusion(it.requiredText("sourceRoot"), kind, it.requiredText("key"), it.getString("label"))
                }.orEmpty(),
                extra,
                root.has("exclusions"),
                root.optBoolean("lyricsOmitted", false),
            )
        }

        private fun JSONObject.requiredText(key: String): String = getString(key).also { require(it.isNotBlank()) { "Missing $key" } }
        private fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it).also { value -> require(value.isNotBlank()) } }
        private fun <T> JSONArray.objects(convert: (JSONObject) -> T): List<T> = (0 until length()).map { convert(getJSONObject(it)) }
    }
}
