package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class BackupRestoreTest {
    private fun document() = JSONObject().put("format", "vt-hires-user-data").put("version", 1)
        .put("settings", JSONObject().put("darkTheme", true).put("vietnamese", true).put("visualMode", false)
            .put("showTranslation", true).put("translationLanguage", "vi").put("navidromeServer", "https://nas").put("navidromeUsername", "user"))
        .apply { listOf("favorites", "lyrics", "translations", "history", "playlists").forEach { put(it, JSONArray()) } }

    @Test fun incompleteBackupIsRejectedWithoutChangingPreferences() = runBlocking {
        val context = RuntimeEnvironment.getApplication() as Context
        val prefs = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("dark_theme", false).commit()
        try {
            UserDataBackup.restore(context, """{"format":"vt-hires-user-data"}""")
            fail("Incomplete backup accepted")
        } catch (_: Exception) { }
        assertFalse(prefs.getBoolean("dark_theme", true))
    }

    @Test fun unsupportedVersionAndMissingLyricContentAreRejected() {
        listOf(document().put("version", 2), document().put("lyrics", JSONArray().put(JSONObject().put("uri", "song"))))
            .forEach { invalid ->
                try { BackupDocument.parse(invalid.toString()); fail("Invalid backup accepted") }
                catch (_: Exception) { }
            }
    }

    @Test fun validRestoreReplacesDataAndRestoresRelationships() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val trackId = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Song"))
            val json = document().put("favorites", JSONArray().put("song"))
                .put("lyrics", JSONArray().put(JSONObject().put("uri", "song").put("content", "new lyrics")))
                .put("playlists", JSONArray().put(JSONObject().put("name", "Road").put("tracks", JSONArray().put("song"))))
            val result = UserDataBackup.restoreDatabase(db, BackupDocument.parse(json.toString()))
            assertEquals(1, result.favorites)
            assertEquals(1, result.lyrics)
            assertEquals(listOf(trackId), db.playlistDao().trackIds(db.playlistDao().getAll().single().id))
            assertNotNull(db.trackDao().findByUri("song")!!.lyricsId)
        } finally { db.close() }
    }

    @Test fun songsMissingFromThisDeviceAreSkippedAndCounted() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val trackId = db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Song"))
            val json = document().put("favorites", JSONArray().put("song").put("gone"))
                .put("history", JSONArray().put(JSONObject().put("uri", "gone").put("playedAt", 1).put("positionMs", 0).put("completed", false)))
                .put("playlists", JSONArray().put(JSONObject().put("name", "Road").put("tracks", JSONArray().put("gone").put("song"))))
            val result = UserDataBackup.restoreDatabase(db, BackupDocument.parse(json.toString()))
            assertEquals(1, result.favorites)
            assertEquals(0, result.history)
            assertEquals(1, result.missingTracks)
            assertEquals(listOf(trackId), db.playlistDao().trackIds(db.playlistDao().getAll().single().id))
        } finally { db.close() }
    }

    @Test fun databaseFailureRollsBackAllEarlierDeletesAndInserts() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try {
            val oldLyrics = db.lyricsDao().upsert(LyricsEntity(uri = "song", content = "original", updatedAt = 0))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "song", title = "Song", isFavorite = true, lyricsId = oldLyrics))
            db.playlistDao().insert(PlaylistEntity(name = "Original playlist"))
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_restore BEFORE INSERT ON playback_history BEGIN SELECT RAISE(ABORT, 'injected failure'); END")
            val json = document().put("lyrics", JSONArray().put(JSONObject().put("uri", "song").put("content", "replacement")))
                .put("history", JSONArray().put(JSONObject().put("uri", "song").put("playedAt", 1).put("positionMs", 0).put("completed", false)))
            try { UserDataBackup.restoreDatabase(db, BackupDocument.parse(json.toString())); fail("Expected database failure") }
            catch (_: Exception) { }
            val track = db.trackDao().findByUri("song")!!
            assertTrue(track.isFavorite)
            assertEquals(oldLyrics, track.lyricsId)
            assertEquals("Original playlist", db.playlistDao().getAll().single().name)
            assertEquals("original", db.maintenanceDao().lyricsBackup().single().content)
        } finally { db.close() }
    }

    @Test fun themeAndSortChoicesTravelWithTheBackup() {
        val context = RuntimeEnvironment.getApplication() as Context
        val prefs = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "system").putBoolean("pure_black", true).putString("library_sort", "added").commit()
        val exported = BackupSettings.export(context)
        prefs.edit().clear().commit()
        BackupSettings.validate(exported)
        BackupSettings.restore(context, exported)
        assertEquals("system", prefs.getString("theme_mode", null))
        assertTrue(prefs.getBoolean("pure_black", false))
        assertEquals("added", prefs.getString("library_sort", null))
    }

    @Test fun aThemeFromAnOldBackupIsNotHiddenByTheNewerSetting() {
        val context = RuntimeEnvironment.getApplication() as Context
        val prefs = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE)
        prefs.edit().putString("theme_mode", "dark").commit()
        UserDataBackup.restoreAppearance(context, document().getJSONObject("settings").put("darkTheme", false))
        assertEquals(hires.vppdangngoan.vthiresaudio.core.common.ThemeMode.LIGHT, hires.vppdangngoan.vthiresaudio.core.common.ThemeMode.read(prefs))
    }
}
