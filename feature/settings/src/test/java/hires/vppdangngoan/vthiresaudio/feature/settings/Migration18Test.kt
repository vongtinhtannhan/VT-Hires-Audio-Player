package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import androidx.room.util.TableInfo
import androidx.room.util.ViewInfo
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import hires.vppdangngoan.vthiresaudio.core.database.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class Migration18Test {
    private val context = RuntimeEnvironment.getApplication()

    private fun version17(): SupportSQLiteOpenHelper {
        val schema = JSONObject(javaClass.getResourceAsStream("/schema17.json")!!.bufferedReader().use { it.readText() }).getJSONObject("database")
        return FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(null)
            .callback(object : SupportSQLiteOpenHelper.Callback(17) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    fun run(list: org.json.JSONArray?, name: String, value: String) { if (list != null) for (i in 0 until list.length())
                        db.execSQL(list.getJSONObject(i).getString("createSql").replace("\${$name}", value.ifEmpty { list.getJSONObject(i).getString("viewName") })) }
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i); val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        run(entity.optJSONArray("indices"), "TABLE_NAME", table)
                    }
                    run(schema.getJSONArray("views"), "VIEW_NAME", "")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            }).build())
    }

    private fun SupportSQLiteDatabase.strings(sql: String) = query(sql).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    @Test fun keepsUserDataAndHideRulesAndMatchesAFreshSchema() {
        val helper = version17()
        val expected = Room.inMemoryDatabaseBuilder(context, MusicDatabase::class.java).build()
        try {
            val db = helper.writableDatabase
            fun track(id: Int, uri: String, folder: String?, excluded: Int = 0) = db.execSQL(
                "INSERT INTO tracks(id,sourceId,uri,title,dateAdded,playCount,isFavorite,modifiedAt,scanGeneration,qualityCategory,folder,isExcluded) VALUES (?,1,?,'T',0,?,1,0,0,'Lossless',?,?)",
                arrayOf<Any?>(id, uri, id, folder, excluded))
            track(1, "smb://1/Album A/CD1/a 100%.flac", "CD1", 1)
            track(2, "smb://1/Album B/CD1/b.flac", "CD1", 1)
            track(3, "content://media/external/audio/media/9", "Mưa")
            track(4, "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2F%C4%90%C3%AAm%2Fs.mp3", "Đêm")
            track(5, "webdav://1/top.flac", null)
            db.execSQL("INSERT INTO library_exclusions(sourceId,kind,`key`,label,createdAt) VALUES (1,'folder','CD1','CD1',5)")
            db.execSQL("INSERT INTO artists(id,name) VALUES (1,'Đàm Vĩnh Hưng')")
            db.execSQL("INSERT INTO albums(id,title,artistId) VALUES (1,'Tình khúc',1)")
            db.execSQL("INSERT INTO playlists(id,name,createdAt,updatedAt) VALUES (2,'Ánh trăng',0,0)")
            db.execSQL("INSERT INTO playlist_tracks(playlistId,trackId,position) VALUES (2,1,0)")
            db.execSQL("INSERT INTO playback_history(id,trackId,playedAt,positionMs,completed) VALUES (3,1,100,500,1)")

            MIGRATION_17_18.migrate(db)

            val fresh = expected.openHelper.writableDatabase
            for (table in listOf("tracks", "albums", "artists", "playlists", "playlist_tracks", "playback_history", "library_exclusions"))
                assertEquals(table, TableInfo.read(fresh, table), TableInfo.read(db, table))
            assertEquals(ViewInfo.read(fresh, "library_tracks"), ViewInfo.read(db, "library_tracks"))
            assertEquals(listOf("/Album A/CD1", "/Album B/CD1", "Mưa", "/Đêm", "/"), db.strings("SELECT folderPath FROM tracks ORDER BY id"))
            assertEquals(listOf("tinh khuc"), db.strings("SELECT titleSort FROM albums"))
            assertEquals(listOf("dam vinh hung"), db.strings("SELECT nameSort FROM artists"))
            assertEquals(listOf("anh trang"), db.strings("SELECT nameSort FROM playlists"))
            assertEquals(listOf("1", "2"), db.strings("SELECT id FROM tracks WHERE isExcluded = 1 ORDER BY id"))
            assertEquals(listOf("3", "4", "5"), db.strings("SELECT id FROM library_tracks ORDER BY id"))
            assertEquals(listOf("1", "2", "3", "4", "5"), db.strings("SELECT playCount FROM tracks WHERE isFavorite = 1 ORDER BY id"))
            assertEquals(listOf("1"), db.strings("SELECT trackId FROM playlist_tracks WHERE playlistId = 2"))
            assertEquals(listOf("500"), db.strings("SELECT positionMs FROM playback_history WHERE trackId = 1"))
            assertEquals(listOf("CD1"), db.strings("SELECT `key` FROM library_exclusions"))
        } finally { expected.close(); helper.close() }
    }
}
