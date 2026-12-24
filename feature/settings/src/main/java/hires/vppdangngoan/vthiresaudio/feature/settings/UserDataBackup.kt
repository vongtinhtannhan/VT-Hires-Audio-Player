package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.withTransaction
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class RestoreSummary(val favorites: Int, val playlists: Int, val history: Int, val lyrics: Int, val translations: Int, val missingTracks: Int)

/** [lyricsOmitted] is true when lyrics and translations did not fit and were left out. */
data class BackupExport(val json: String, val lyricsOmitted: Boolean)

object UserDataBackup {
    internal const val MAX_BACKUP_CHARS = 16 * 1024 * 1024

    suspend fun export(context: Context): BackupExport = withContext(Dispatchers.IO) {
        val db = MusicDatabaseProvider.get(context)
        db.withTransaction {
        val maintenance = db.maintenanceDao()
        val root = JSONObject().put("format", "vt-hires-user-data").put("version", 1).put("createdAt", System.currentTimeMillis())
        val appPrefs = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        val lyricPrefs = context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE)
        val nav = NavidromeCredentialStore(context).load()
        root.put("settings", JSONObject()
            .put("darkTheme", appPrefs.getBoolean("dark_theme", true))
            .put("vietnamese", appPrefs.getBoolean("vietnamese", true))
            .put("visualMode", appPrefs.getBoolean("visual_mode", false))
            .put("showTranslation", lyricPrefs.getBoolean("show_translation", true))
            .put("translationLanguage", lyricPrefs.getString("language", "vi"))
            .put("navidromeServer", nav.server)
            .put("navidromeUsername", nav.username))
        root.put("favorites", JSONArray(maintenance.favoriteTrackUris()))
        root.put("history", JSONArray().apply { maintenance.historyBackup().forEach { put(JSONObject().put("uri", it.trackUri).put("playedAt", it.playedAt).put("positionMs", it.positionMs).put("completed", it.completed).put("outputDevice", it.outputDevice)) } })
        root.put("lyrics", JSONArray().apply { maintenance.lyricsBackup().forEach { put(JSONObject().put("uri", it.trackUri).put("content", it.content)) } })
        root.put("translations", JSONArray().apply { maintenance.translationsBackup().forEach { put(JSONObject().put("uri", it.trackUri).put("language", it.language).put("content", it.content)) } })
        val playlistEntries = maintenance.playlistBackup().groupBy { it.playlistId }
        root.put("playlists", JSONArray().apply { db.playlistDao().getAll().forEach { playlist ->
            put(JSONObject().put("name", playlist.name).put("tracks", JSONArray(playlistEntries[playlist.id].orEmpty().map { it.trackUri })))
        } })
        val roots = db.musicSourceDao().getAll().associateBy { it.id }
        root.put("exclusions", JSONArray().apply { db.libraryExclusionDao().getAll().filter { it.kind == "track" || it.kind == "folder" }.forEach { rule ->
            roots[rule.sourceId]?.let { source -> put(JSONObject().put("sourceRoot", source.rootUri).put("kind", rule.kind).put("key", rule.key).put("label", rule.label)) }
        } })
        root.put("extraSettings", BackupSettings.export(context))
        val full = root.toString()
        if (full.length <= MAX_BACKUP_CHARS) return@withTransaction BackupExport(full, false)
        // Lyrics can be fetched again; favorites, playlists and history cannot. Keep those rather
        // than refusing to back up anything.
        root.put("lyrics", JSONArray()).put("translations", JSONArray()).put("lyricsOmitted", true)
        val slim = root.toString()
        require(slim.length <= MAX_BACKUP_CHARS) { "Backup is too large" }
        BackupExport(slim, true)
        }
    }

    suspend fun restore(context: Context, json: String): RestoreSummary = withContext(Dispatchers.IO) {
        val parsed = BackupDocument.parse(json)
        hires.vppdangngoan.vthiresaudio.source.navidrome.upgradeCurrentNavidromeSource(context)
        val aliases = context.getSharedPreferences("navidrome_legacy_aliases", Context.MODE_PRIVATE)
        fun canonical(uri: String): String = hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeIdentity.legacyBackupUri(
            parsed.settings.getString("navidromeServer"), parsed.settings.getString("navidromeUsername"), uri, aliases.getString(uri, null))
        val backup = parsed.copy(
            favorites = parsed.favorites.map { canonical(it) },
            lyrics = parsed.lyrics.map { it.copy(uri = canonical(it.uri)) },
            translations = parsed.translations.map { it.copy(uri = canonical(it.uri)) },
            history = parsed.history.map { it.copy(uri = canonical(it.uri)) },
            playlists = parsed.playlists.map { it.copy(tracks = it.tracks.map { uri -> canonical(uri) }) },
        )
        val db = MusicDatabaseProvider.get(context)
        androidx.work.WorkManager.getInstance(context).cancelAllWork().result.get()
        val summary = LibraryMutationGate.maintain { restoreDatabase(db, backup) }
        // Preferences are only changed after the database transaction commits.
        val settings = backup.settings
        restoreAppearance(context, settings)
        context.getSharedPreferences("lyrics_preferences", Context.MODE_PRIVATE).edit()
            .putBoolean("show_translation", settings.getBoolean("showTranslation"))
            .putString("language", settings.getString("translationLanguage")).apply()
        BackupSettings.restore(context, backup.extraSettings)
        val saved = NavidromeCredentialStore(context).load()
        val restoredServer = settings.getString("navidromeServer")
        val restoredUser = settings.getString("navidromeUsername")
        if (saved.server != restoredServer || saved.username != restoredUser) {
            hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeCredentialVault.save(context, restoredServer, restoredUser, "").getOrThrow()
        }
        summary
    }

    /** Clears the newer `theme_mode` first: a backup that has one puts it back, an older one means its light/dark switch. */
    internal fun restoreAppearance(context: Context, settings: JSONObject) {
        context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).edit()
            .remove(hires.vppdangngoan.vthiresaudio.core.common.ThemeMode.KEY)
            .putBoolean("dark_theme", settings.getBoolean("darkTheme"))
            .putBoolean("vietnamese", settings.getBoolean("vietnamese"))
            .putBoolean("visual_mode", settings.getBoolean("visualMode")).apply()
    }

    internal suspend fun restoreDatabase(db: MusicDatabase, backup: BackupDocument): RestoreSummary = db.withTransaction {
        val maintenance = db.maintenanceDao()
        val tracks = db.trackDao()
        val allUris = (backup.favorites + backup.lyrics.map { it.uri } + backup.translations.map { it.uri } +
            backup.history.map { it.uri } + backup.playlists.flatMap { it.tracks }).distinct()
        val byUri = allUris.chunked(500).flatMap { tracks.findIncludingExcluded(it) }.groupBy { it.uri }
        val resolved = byUri.filterValues { it.size == 1 }.mapValues { it.value.single() }
        // No match at all means the library has not been scanned: replacing would only erase data.
        require(allUris.isEmpty() || resolved.isNotEmpty()) { "Cannot restore: none of the backup's songs are in the library. Scan the music sources before restoring; existing data has been preserved." }
        val sourceIds = db.musicSourceDao().getAll().groupBy { it.rootUri }
        val exclusions = backup.exclusions.filter { sourceIds[it.sourceRoot]?.size == 1 }
        val missing = allUris.count { it !in resolved }
        var favorites = 0; var playlists = 0; var history = 0; var lyrics = 0; var translations = 0
        maintenance.clearFavorites(); maintenance.clearHistory(); maintenance.clearPlaylistTracks()
        maintenance.clearPlaylists()
        // A backup written without lyrics must not erase the lyrics already in the library.
        if (!backup.lyricsOmitted) { maintenance.clearTranslations(); maintenance.unlinkLyrics(); maintenance.clearLyrics() }
        val favoriteIds = backup.favorites.mapNotNull { resolved[it]?.id }
        favoriteIds.chunked(500).forEach { maintenance.favoriteBatch(it, System.currentTimeMillis()) }
        favorites = favoriteIds.size
        backup.lyrics.forEach { item ->
            resolved[item.uri]?.let { track ->
                val id = db.lyricsDao().upsert(LyricsEntity(uri = track.uri, content = item.content, updatedAt = System.currentTimeMillis()))
                tracks.setLyricsId(track.id, id); lyrics++
            }
        }
        backup.translations.forEach { item ->
            resolved[item.uri]?.let { track ->
                db.lyricsTranslationDao().upsert(LyricsTranslationEntity(track.id, item.language, item.content, System.currentTimeMillis())); translations++
            }
        }
        backup.history.mapNotNull { item -> resolved[item.uri]?.let { track -> PlaybackHistoryEntity(trackId = track.id,
            playedAt = item.playedAt, positionMs = item.positionMs, completed = item.completed, outputDevice = item.output) } }
            .chunked(500).forEach { batch ->
                maintenance.insertHistoryBatch(batch)
                history += batch.size
            }
        backup.playlists.forEach { item ->
            val id = db.playlistDao().insert(PlaylistEntity(name = item.name, createdAt = System.currentTimeMillis(), updatedAt = System.currentTimeMillis()))
            item.tracks.mapNotNull { resolved[it]?.id }.mapIndexed { index, trackId -> PlaylistTrackEntity(id, trackId, index) }
                .chunked(500).forEach { maintenance.insertPlaylistBatch(it) }
            playlists++
        }
        if (backup.exclusionsPresent) db.libraryExclusionDao().clearRules()
        exclusions.forEach { rule -> db.libraryExclusionDao().save(LibraryExclusionEntity(
            sourceIds.getValue(rule.sourceRoot).single().id, rule.kind, rule.key, rule.label)) }
        db.libraryExclusionDao().refreshVisibility()
        RestoreSummary(favorites, playlists, history, lyrics, translations, missing)
    }
}
