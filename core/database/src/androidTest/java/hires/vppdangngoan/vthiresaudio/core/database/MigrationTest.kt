package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        MusicDatabase::class.java,
    )

    @Test
    fun migrate9To10AllowsMultipleLanguagesPerTrack() {
        helper.createDatabase("migration-test-9-10", 9).apply {
            execSQL("INSERT INTO lyrics_translations(trackId, language, content, updatedAt) VALUES (1, 'vi', 'xin chào', 0)")
            close()
        }
        val database = helper.runMigrationsAndValidate("migration-test-9-10", 10, true, MIGRATION_9_10)
        database.query("SELECT trackId, language, content FROM lyrics_translations").use { cursor ->
            org.junit.Assert.assertTrue(cursor.count >= 1)
        }
        // Bản dịch ngôn ngữ thứ hai cho cùng track phải insert được với PK composite.
        database.execSQL("INSERT INTO lyrics_translations(trackId, language, content, updatedAt) VALUES (1, 'en', 'hello', 0)")
        database.query("SELECT COUNT(*) FROM lyrics_translations WHERE trackId = 1").use { cursor ->
            cursor.moveToFirst()
            org.junit.Assert.assertEquals(2, cursor.getInt(0))
        }
        database.close()
    }

    @Test
    fun migrate8To9AddsQualityCategoryAndIndex() {
        helper.createDatabase("migration-test", 8).close()
        val database = helper.runMigrationsAndValidate("migration-test", 9, true, MIGRATION_8_9)
        database.query("PRAGMA table_info(tracks)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            val names = buildSet { while (cursor.moveToNext()) add(cursor.getString(nameIndex)) }
            assertTrue("qualityCategory" in names)
        }
        database.query("PRAGMA index_list(tracks)").use { cursor ->
            val nameIndex = cursor.getColumnIndex("name")
            val indexes = buildSet { while (cursor.moveToNext()) add(cursor.getString(nameIndex)) }
            assertTrue("index_tracks_qualityCategory" in indexes)
        }
        database.close()
    }
}
