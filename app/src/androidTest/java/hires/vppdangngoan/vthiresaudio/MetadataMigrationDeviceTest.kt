package hires.vppdangngoan.vthiresaudio

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class MetadataMigrationDeviceTest {
    @Test fun migrateRealDatabaseFrom12To13WithoutLosingUserRelationships() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(context.packageName.endsWith(".validation"))
        val name = "metadata-device-migration.db"
        context.deleteDatabase(name)
        val schema = JSONObject(instrumentation.context.assets.open("schema12.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(name).callback(object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    val entities = schema.getJSONArray("entities")
                    for (i in 0 until entities.length()) {
                        val entity = entities.getJSONObject(i)
                        val table = entity.getString("tableName")
                        db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                        val indexes = entity.optJSONArray("indices")
                        if (indexes != null) for (j in 0 until indexes.length())
                            db.execSQL(indexes.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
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
        helper.writableDatabase.apply {
            execSQL("INSERT INTO tracks(id,sourceId,uri,title,dateAdded,playCount,isFavorite,modifiedAt,scanGeneration,qualityCategory,isExcluded) VALUES (7,1,'migration-song',?,123,9,1,456,1,'Lossless',0)", arrayOf(java.text.Normalizer.normalize("Đặng Thái Sơn", java.text.Normalizer.Form.NFD)))
            execSQL("INSERT INTO playlists(id,name,createdAt,updatedAt) VALUES (2,'Keep',0,0)")
            execSQL("INSERT INTO playlist_tracks(playlistId,trackId,position) VALUES (2,7,0)")
            execSQL("INSERT INTO playback_history(id,trackId,playedAt,positionMs,completed) VALUES (3,7,100,500,0)")
        }
        helper.close()
        val db = Room.databaseBuilder(context, MusicDatabase::class.java, name).addMigrations(MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16, MIGRATION_16_17, MIGRATION_17_18).build()
        try {
            val track = db.trackDao().findByUri("migration-song")!!
            assertEquals(7L, track.id)
            assertEquals("Đặng Thái Sơn", track.title)
            assertTrue(track.isFavorite)
            assertEquals(9, track.playCount)
            assertEquals(listOf(7L), db.playlistDao().trackIds(2))
            assertEquals(1, db.maintenanceDao().historyCount())
            assertNotNull(track.originalMetadata)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
