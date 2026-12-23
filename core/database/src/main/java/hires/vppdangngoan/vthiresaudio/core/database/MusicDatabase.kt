package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [MusicSourceEntity::class, ArtistEntity::class, AlbumEntity::class, TrackEntity::class, ScanSeenEntity::class, PlaylistEntity::class, PlaylistTrackEntity::class, PlaybackHistoryEntity::class, ArtworkEntity::class, LyricsEntity::class, LyricsTranslationEntity::class, LibraryExclusionEntity::class], views = [LibraryTrackView::class], version = 18, exportSchema = true)
abstract class MusicDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun libraryDao(): LibraryDao
    abstract fun musicSourceDao(): MusicSourceDao
    abstract fun artworkDao(): ArtworkDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun lyricsTranslationDao(): LyricsTranslationDao
    abstract fun maintenanceDao(): MaintenanceDao
    abstract fun playbackHistoryDao(): PlaybackHistoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun libraryExclusionDao(): LibraryExclusionDao
}

val MIGRATION_11_12 = androidx.room.migration.Migration(11, 12) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN isExcluded INTEGER NOT NULL DEFAULT 0")
    database.execSQL("CREATE TABLE IF NOT EXISTS library_exclusions (sourceId INTEGER NOT NULL, kind TEXT NOT NULL, `key` TEXT NOT NULL, label TEXT NOT NULL, createdAt INTEGER NOT NULL, PRIMARY KEY(sourceId, kind, `key`))")
    database.execSQL("CREATE VIEW `library_tracks` AS SELECT * FROM tracks WHERE isExcluded = 0")
}

val MIGRATION_1_2 = androidx.room.migration.Migration(1, 2) { database ->
    database.execSQL("CREATE TABLE IF NOT EXISTS artwork (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uri TEXT NOT NULL, mimeType TEXT, data BLOB NOT NULL, updatedAt INTEGER NOT NULL)")
    database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_artwork_uri ON artwork(uri)")
}

val MIGRATION_2_3 = androidx.room.migration.Migration(2, 3) { database ->
    database.execSQL("CREATE TABLE IF NOT EXISTS lyrics (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uri TEXT NOT NULL, content TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
}

val MIGRATION_3_4 = androidx.room.migration.Migration(3, 4) { database ->
    database.execSQL("CREATE TABLE IF NOT EXISTS lyrics_translations (trackId INTEGER NOT NULL PRIMARY KEY, language TEXT NOT NULL, content TEXT NOT NULL, updatedAt INTEGER NOT NULL)")
}

val MIGRATION_4_5 = androidx.room.migration.Migration(4, 5) { database ->
    database.execSQL("ALTER TABLE playback_history ADD COLUMN outputDevice TEXT")
}

val MIGRATION_5_6 = androidx.room.migration.Migration(5, 6) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN favoriteAt INTEGER")
    database.execSQL("UPDATE tracks SET favoriteAt = dateAdded WHERE isFavorite = 1")
}

val MIGRATION_6_7 = androidx.room.migration.Migration(6, 7) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
    database.execSQL("ALTER TABLE tracks ADD COLUMN scanGeneration INTEGER NOT NULL DEFAULT 0")
    database.execSQL("ALTER TABLE tracks ADD COLUMN folder TEXT")
    database.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_folder ON tracks(folder)")
    database.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_scanGeneration ON tracks(scanGeneration)")
    database.execSQL("CREATE TABLE artwork_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, uri TEXT NOT NULL, mimeType TEXT, data BLOB, updatedAt INTEGER NOT NULL, filePath TEXT, thumbnailPath TEXT)")
    database.execSQL("INSERT INTO artwork_new(id, uri, mimeType, data, updatedAt) SELECT id, uri, mimeType, data, updatedAt FROM artwork")
    database.execSQL("DROP TABLE artwork")
    database.execSQL("ALTER TABLE artwork_new RENAME TO artwork")
    database.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_artwork_uri ON artwork(uri)")
    database.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `tracks_fts` USING FTS4(`title` TEXT NOT NULL, `albumArtist` TEXT, `genre` TEXT, content=`tracks`)")
    database.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_BEFORE_UPDATE BEFORE UPDATE ON `tracks` BEGIN DELETE FROM `tracks_fts` WHERE `docid`=OLD.`rowid`; END")
    database.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_BEFORE_DELETE BEFORE DELETE ON `tracks` BEGIN DELETE FROM `tracks_fts` WHERE `docid`=OLD.`rowid`; END")
    database.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_AFTER_UPDATE AFTER UPDATE ON `tracks` BEGIN INSERT INTO `tracks_fts`(`docid`, `title`, `albumArtist`, `genre`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`albumArtist`, NEW.`genre`); END")
    database.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_tracks_fts_AFTER_INSERT AFTER INSERT ON `tracks` BEGIN INSERT INTO `tracks_fts`(`docid`, `title`, `albumArtist`, `genre`) VALUES (NEW.`rowid`, NEW.`title`, NEW.`albumArtist`, NEW.`genre`); END")
    database.execSQL("INSERT INTO tracks_fts(tracks_fts) VALUES('rebuild')")
}

val MIGRATION_7_8 = androidx.room.migration.Migration(7, 8) { database ->
    database.execSQL("CREATE TABLE IF NOT EXISTS scan_seen (sourceId INTEGER NOT NULL, uri TEXT NOT NULL, generation INTEGER NOT NULL, PRIMARY KEY(sourceId, uri))")
    database.execSQL("CREATE INDEX IF NOT EXISTS index_scan_seen_generation ON scan_seen(generation)")
}

val MIGRATION_9_10 = androidx.room.migration.Migration(9, 10) { database ->
    // Cho phép nhiều bản dịch mỗi track: PK (trackId) -> PK (trackId, language), giữ dữ liệu cũ.
    database.execSQL("CREATE TABLE IF NOT EXISTS lyrics_translations_new (trackId INTEGER NOT NULL, language TEXT NOT NULL, content TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(trackId, language))")
    database.execSQL("INSERT OR IGNORE INTO lyrics_translations_new(trackId, language, content, updatedAt) SELECT trackId, language, content, updatedAt FROM lyrics_translations")
    database.execSQL("DROP TABLE lyrics_translations")
    database.execSQL("ALTER TABLE lyrics_translations_new RENAME TO lyrics_translations")
}

val MIGRATION_8_9 = androidx.room.migration.Migration(8, 9) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN qualityCategory TEXT NOT NULL DEFAULT 'Unknown'")
    database.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_qualityCategory ON tracks(qualityCategory)")
    // Compute initial values based on existing data
    database.execSQL("""
        UPDATE tracks SET qualityCategory = 
        CASE 
            WHEN (bitDepth > 16 OR bitrate > 1500 OR sampleRate > 48000) AND LOWER(COALESCE(codec, '')) IN ('flac', 'wav') THEN 'Hires'
            WHEN LOWER(COALESCE(codec, '')) IN ('flac', 'alac', 'wav', 'ape', 'aiff') THEN 'Lossless'
            ELSE 'Lossy'
        END
    """)
}

/** Reclassify existing remote rows and unify quality labels with new imports. */
val MIGRATION_10_11 = androidx.room.migration.Migration(10, 11) { database ->
    database.execSQL("""
        UPDATE tracks SET qualityCategory = CASE
          WHEN LOWER(COALESCE(codec, '')) IN ('flac', 'alac', 'wav', 'ape', 'aiff', 'aif')
            AND (bitDepth > 16 OR sampleRate > 48000) THEN 'Hires'
          WHEN LOWER(COALESCE(codec, '')) IN ('flac', 'alac', 'wav', 'ape', 'aiff', 'aif') THEN 'Lossless'
          WHEN codec IS NULL OR TRIM(codec) = '' THEN 'Unknown'
          ELSE 'Lossy' END
    """)
}

/** Preserve source metadata and trigger one refresh with the new parser. */
val MIGRATION_12_13 = androidx.room.migration.Migration(12, 13) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN metadataEdited INTEGER NOT NULL DEFAULT 0")
    database.execSQL("ALTER TABLE tracks ADD COLUMN metadataVersion INTEGER NOT NULL DEFAULT 0")
    database.execSQL("ALTER TABLE tracks ADD COLUMN sidecarFingerprint TEXT")
    database.execSQL("ALTER TABLE tracks ADD COLUMN originalMetadata TEXT")
    database.execSQL("ALTER TABLE tracks ADD COLUMN artistName TEXT")
    database.execSQL("UPDATE tracks SET artistName = (SELECT name FROM artists WHERE artists.id = tracks.artistId)")
    database.execSQL("CREATE INDEX IF NOT EXISTS index_tracks_uri ON tracks(uri)")
    database.query("SELECT id, title, albumArtist, genre, artistName FROM tracks").use { cursor ->
        while (cursor.moveToNext()) {
            val title = cursor.getString(1)
            val artist = if (cursor.isNull(2)) null else cursor.getString(2)
            val genre = if (cursor.isNull(3)) null else cursor.getString(3)
            val performer = if (cursor.isNull(4)) null else cursor.getString(4)
            val original = org.json.JSONObject().put("artistName", performer).put("title", title).put("albumArtist", artist).put("genre", genre).toString()
            database.execSQL("UPDATE tracks SET title = ?, albumArtist = ?, genre = ?, artistName = ?, originalMetadata = ? WHERE id = ?",
                arrayOf<Any?>(hires.vppdangngoan.vthiresaudio.core.model.MetadataText.clean(title),
                    artist?.let(hires.vppdangngoan.vthiresaudio.core.model.MetadataText::clean),
                    genre?.let(hires.vppdangngoan.vthiresaudio.core.model.MetadataText::clean), performer?.let(hires.vppdangngoan.vthiresaudio.core.model.MetadataText::clean), original, cursor.getLong(0)))
        }
    }
    normalizeMetadataIdentities(database)
    database.execSQL("DROP VIEW IF EXISTS library_tracks")
    database.execSQL("CREATE VIEW `library_tracks` AS SELECT * FROM tracks WHERE isExcluded = 0")
}

/**
 * The `tracks_fts` table and its four sync triggers were never queried (search uses GLOB) yet
 * ran on every `UPDATE tracks`. Drop them, and index the two columns that orphan cleanup scans.
 */
val MIGRATION_13_14 = androidx.room.migration.Migration(13, 14) { database ->
    listOf("BEFORE_UPDATE", "BEFORE_DELETE", "AFTER_UPDATE", "AFTER_INSERT").forEach { suffix ->
        database.execSQL("DROP TRIGGER IF EXISTS room_fts_content_sync_tracks_fts_$suffix")
    }
    database.execSQL("DROP TABLE IF EXISTS `tracks_fts`")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_artworkId` ON `tracks` (`artworkId`)")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_lyricsId` ON `tracks` (`lyricsId`)")
}


/**
 * SQLite's NOCASE folds only ASCII, so title order and search were wrong for Vietnamese and could not
 * use an index. Store a folded sort key and a search key, index the sort order, and replace the
 * history index with one that covers "latest play per track".
 */
val MIGRATION_14_15 = androidx.room.migration.Migration(14, 15) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN titleSort TEXT NOT NULL DEFAULT ''")
    database.execSQL("ALTER TABLE tracks ADD COLUMN searchKey TEXT NOT NULL DEFAULT ''")
    class Row(val id: Long, val title: String, val artist: String?, val albumArtist: String?, val genre: String?, val year: Int?)
    val rows = ArrayList<Row>()
    database.query("SELECT id, title, artistName, albumArtist, genre, year FROM tracks").use { cursor ->
        while (cursor.moveToNext()) rows += Row(
            cursor.getLong(0), cursor.getString(1),
            if (cursor.isNull(2)) null else cursor.getString(2), if (cursor.isNull(3)) null else cursor.getString(3),
            if (cursor.isNull(4)) null else cursor.getString(4), if (cursor.isNull(5)) null else cursor.getInt(5),
        )
    }
    val update = database.compileStatement("UPDATE tracks SET titleSort = ?, searchKey = ? WHERE id = ?")
    try {
        rows.forEach { row ->
            update.clearBindings()
            update.bindString(1, hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(row.title))
            update.bindString(2, searchKeyOf(row.title, row.artist, row.albumArtist, row.genre, row.year))
            update.bindLong(3, row.id)
            update.executeUpdateDelete()
        }
    } finally { update.close() }
    database.execSQL("DROP INDEX IF EXISTS `index_tracks_title`")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isExcluded_titleSort` ON `tracks` (`isExcluded`, `titleSort`)")
    database.execSQL("DROP INDEX IF EXISTS `index_playback_history_trackId`")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_trackId_playedAt` ON `playback_history` (`trackId`, `playedAt`)")
}


/**
 * Albums become one per title: same-named albums that differed only by artist or album artist (for
 * example a compilation whose tracks carry their own artists) are merged into the oldest row.
 */
val MIGRATION_15_16 = androidx.room.migration.Migration(15, 16) { database ->
    mergeSameTitleAlbums(database)
}

/** Indexes for the home screen lists, which otherwise sort the whole library on every change. */
val MIGRATION_16_17 = androidx.room.migration.Migration(16, 17) { database ->
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isExcluded_playCount_lastPlayedAt` ON `tracks` (`isExcluded`, `playCount`, `lastPlayedAt`)")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isExcluded_dateAdded` ON `tracks` (`isExcluded`, `dateAdded`)")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_isFavorite_titleSort` ON `tracks` (`isFavorite`, `titleSort`)")
}

/**
 * Folders get a key that tells `Album A/CD1` from `Album B/CD1`, and albums, artists and playlists get
 * the same folded sort key as songs, which also lets a search find songs by album name. Hide rules are
 * left as they are: a bare folder name keeps hiding what it hid. MediaStore ids do not hold a path, so
 * those songs keep the folder name as key until the next scan fills in the path.
 */
val MIGRATION_17_18 = androidx.room.migration.Migration(17, 18) { database ->
    database.execSQL("ALTER TABLE tracks ADD COLUMN folderPath TEXT")
    database.execSQL("ALTER TABLE albums ADD COLUMN titleSort TEXT NOT NULL DEFAULT ''")
    database.execSQL("ALTER TABLE artists ADD COLUMN nameSort TEXT NOT NULL DEFAULT ''")
    database.execSQL("ALTER TABLE playlists ADD COLUMN nameSort TEXT NOT NULL DEFAULT ''")
    fun fill(select: String, updateSql: String, value: (android.database.Cursor) -> String) {
        val rows = ArrayList<Pair<Long, String>>()
        database.query(select).use { cursor -> while (cursor.moveToNext()) rows += cursor.getLong(0) to value(cursor) }
        val update = database.compileStatement(updateSql)
        try {
            rows.forEach { (id, text) ->
                update.clearBindings()
                update.bindString(1, text)
                update.bindLong(2, id)
                update.executeUpdateDelete()
            }
        } finally { update.close() }
    }
    val key = hires.vppdangngoan.vthiresaudio.core.model.MetadataText::sortKey
    fill("SELECT id, title FROM albums", "UPDATE albums SET titleSort = ? WHERE id = ?") { key(it.getString(1)) }
    fill("SELECT id, name FROM artists", "UPDATE artists SET nameSort = ? WHERE id = ?") { key(it.getString(1)) }
    fill("SELECT id, name FROM playlists", "UPDATE playlists SET nameSort = ? WHERE id = ?") { key(it.getString(1)) }
    fill("SELECT id, uri, folder FROM tracks", "UPDATE tracks SET folderPath = ? WHERE id = ?") {
        libraryFolderPath(TrackEntity(sourceId = 0, uri = it.getString(1), title = "", folder = if (it.isNull(2)) null else it.getString(2)))
    }
    database.execSQL("DROP INDEX IF EXISTS `index_tracks_folder`")
    database.execSQL("CREATE INDEX IF NOT EXISTS `index_tracks_folderPath` ON `tracks` (`folderPath`)")
    database.execSQL("DROP VIEW IF EXISTS library_tracks")
    database.execSQL("CREATE VIEW `library_tracks` AS SELECT * FROM tracks WHERE isExcluded = 0")
}

fun mergeSameTitleAlbums(database: androidx.sqlite.db.SupportSQLiteDatabase) {
    database.execSQL("""
        UPDATE tracks SET albumId = (
            SELECT MIN(same.id) FROM albums AS own JOIN albums AS same ON same.title = own.title WHERE own.id = tracks.albumId
        ) WHERE albumId IS NOT NULL
    """)
    database.execSQL("""
        UPDATE albums SET year = (SELECT MAX(same.year) FROM albums AS same WHERE same.title = albums.title)
        WHERE year IS NULL AND id IN (SELECT MIN(id) FROM albums GROUP BY title)
    """)
    database.execSQL("DELETE FROM albums WHERE id NOT IN (SELECT MIN(id) FROM albums GROUP BY title)")
}
