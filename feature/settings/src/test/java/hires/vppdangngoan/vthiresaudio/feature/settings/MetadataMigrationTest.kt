package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.text.Normalizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class MetadataMigrationTest {
    @Test fun version12UpgradePreservesIdentityFavoritesPlaylistHistoryAndRawText() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val name = "metadata-migration-test.db"

        val schema = JSONObject(javaClass.getResourceAsStream("/schema12.json")!!.bufferedReader().use { it.readText() }).getJSONObject("database")
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null).callback(object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indices = entity.optJSONArray("indices")
                        if (indices != null) for (j in 0 until indices.length())
                            db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                    }
                    val views = schema.getJSONArray("views")
                    for (i in 0 until views.length()) {
                        val view = views.getJSONObject(i)
                        db.execSQL(view.getString("createSql").replace("\${VIEW_NAME}", view.getString("viewName")))
                    }
                    val setup = schema.getJSONArray("setupQueries")
                    for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
        val title = Normalizer.normalize("Đặng Thái Sơn", Normalizer.Form.NFD)
        helper.writableDatabase.apply {
            execSQL("INSERT INTO artists(id,name) VALUES (1, 'Đặng Thái Sơn')")
            execSQL("INSERT INTO artists(id,name) VALUES (2, ?)", arrayOf(title))
            execSQL("INSERT INTO albums(id,title,artistId) VALUES (1,'Album',1)")
            execSQL("INSERT INTO albums(id,title,artistId) VALUES (2,'Album',2)")
            execSQL("INSERT INTO tracks(id,sourceId,uri,title,dateAdded,playCount,isFavorite,modifiedAt,scanGeneration,qualityCategory,isExcluded) VALUES (7,1,'song',?,123,9,1,456,1,'Lossless',0)", arrayOf(title))
            execSQL("UPDATE tracks SET artistId = 2, albumId = 2 WHERE id = 7")
            execSQL("INSERT INTO playlists(id,name,createdAt,updatedAt) VALUES (2,'Keep',0,0)")
            execSQL("INSERT INTO playlist_tracks(playlistId,trackId,position) VALUES (2,7,0)")
            execSQL("INSERT INTO playback_history(id,trackId,playedAt,positionMs,completed) VALUES (3,7,100,500,0)")
        }
        val migrated = helper.writableDatabase
        MIGRATION_12_13.migrate(migrated)
        // The v12 schema still has the FTS table and its triggers; 13→14 must remove them.
        MIGRATION_13_14.migrate(migrated)
        MIGRATION_14_15.migrate(migrated)
        MIGRATION_15_16.migrate(migrated)
        MIGRATION_16_17.migrate(migrated)
        MIGRATION_17_18.migrate(migrated)
        migrated.query("SELECT COUNT(*) FROM sqlite_master WHERE name = 'tracks_fts' OR name LIKE 'room_fts_content_sync_tracks_fts%'").use { c ->
            assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0))
        }
        val expected = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            for (table in listOf("tracks", "artists", "albums", "playlists", "playlist_tracks", "playback_history")) {
                assertEquals(table, androidx.room.util.TableInfo.read(expected.openHelper.writableDatabase, table), androidx.room.util.TableInfo.read(migrated, table))
            }
            migrated.query("SELECT id,title,originalMetadata,isFavorite,playCount,artistId,albumId,artistName,metadataEdited,metadataVersion FROM tracks WHERE uri = 'song'").use { track ->
                assertTrue(track.moveToFirst())
                assertEquals(7L, track.getLong(0))
                assertEquals("Đặng Thái Sơn", track.getString(1))
                assertTrue(track.getString(2).contains(title))
                assertEquals(1, track.getInt(3))
                assertEquals(9, track.getInt(4))
                assertEquals(1L, track.getLong(5))
                assertEquals(1L, track.getLong(6))
                assertEquals("Đặng Thái Sơn", track.getString(7))
                assertEquals(0, track.getInt(8))
                assertEquals(0, track.getInt(9))
            }
            migrated.query("SELECT trackId FROM playlist_tracks WHERE playlistId = 2").use { c -> assertTrue(c.moveToFirst()); assertEquals(7L, c.getLong(0)) }
            migrated.query("SELECT COUNT(*) FROM playback_history").use { c -> assertTrue(c.moveToFirst()); assertEquals(1, c.getInt(0)) }
        } finally { expected.close(); helper.close() }
    }
}
