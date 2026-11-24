package hires.vppdangngoan.vthiresaudio.core.database

import android.net.Uri
import androidx.room.Dao
import androidx.room.DatabaseView
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

private const val EXCLUSION_MATCH_SQL = "EXISTS (SELECT 1 FROM library_exclusions e WHERE e.sourceId = tracks.sourceId AND ((e.kind = 'track' AND e.`key` = tracks.uri) OR (e.kind = 'folder' AND e.`key` = tracks.folder)))"

/** Folder groups use the same key as the library and are scoped to a source. */
fun libraryFolderKey(track: TrackEntity): String = track.folder?.takeIf(String::isNotBlank)
    ?: Uri.decode(track.uri).substringBeforeLast('/').substringAfterLast('/').ifBlank { "Root" }

@DatabaseView(value = "SELECT * FROM tracks WHERE isExcluded = 0", viewName = "library_tracks")
data class LibraryTrackView(@Embedded val track: TrackEntity)

@Entity(tableName = "library_exclusions", primaryKeys = ["sourceId", "kind", "key"])
data class LibraryExclusionEntity(
    val sourceId: Long,
    val kind: String,
    val key: String,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun matches(track: TrackEntity): Boolean = sourceId == track.sourceId && when (kind) {
        "track" -> key == track.uri
        "folder" -> key == libraryFolderKey(track)
        else -> false
    }
}

@Dao
interface LibraryExclusionDao {
    @Query("DELETE FROM library_exclusions")
    suspend fun clearRules()
    @Query("SELECT * FROM library_exclusions ORDER BY createdAt DESC, label")
    fun observeAll(): Flow<List<LibraryExclusionEntity>>

    @Query("SELECT * FROM library_exclusions ORDER BY createdAt DESC, label")
    suspend fun getAll(): List<LibraryExclusionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(rule: LibraryExclusionEntity)

    @Query("DELETE FROM library_exclusions WHERE sourceId = :sourceId AND kind = :kind AND `key` = :key")
    suspend fun removeRule(sourceId: Long, kind: String, key: String)

    // Avoid firing FTS update triggers for every unchanged song in a large library.
    @Query("UPDATE tracks SET isExcluded = $EXCLUSION_MATCH_SQL WHERE isExcluded != $EXCLUSION_MATCH_SQL")
    suspend fun refreshVisibility()

    @Query("UPDATE tracks SET folder = :folder WHERE id = :trackId AND (folder IS NULL OR TRIM(folder) = '')")
    suspend fun fillMissingFolder(trackId: Long, folder: String)

    @Query("SELECT uri FROM tracks WHERE isExcluded = 1")
    suspend fun excludedUris(): List<String>

    @Transaction
    suspend fun excludeTrack(track: TrackEntity): List<String> {
        fillMissingFolder(track.id, libraryFolderKey(track))
        save(LibraryExclusionEntity(track.sourceId, "track", track.uri, track.title))
        refreshVisibility()
        return excludedUris()
    }

    @Query("SELECT * FROM tracks WHERE id IN (:ids)")
    suspend fun tracksByIds(ids: List<Long>): List<TrackEntity>

    /** Hides tracks (reversible from "Excluded items"); files, playlists and history are untouched. */
    @Transaction
    suspend fun excludeTracksById(ids: List<Long>): List<String> {
        val tracks = ids.distinct().chunked(500).flatMap { tracksByIds(it) }
        tracks.forEach { fillMissingFolder(it.id, libraryFolderKey(it)) }
        tracks.forEach { save(LibraryExclusionEntity(it.sourceId, "track", it.uri, it.title)) }
        refreshVisibility()
        return excludedUris()
    }

    @Transaction
    suspend fun excludeFolders(tracks: List<TrackEntity>): List<String> {
        tracks.forEach { fillMissingFolder(it.id, libraryFolderKey(it)) }
        tracks.map { LibraryExclusionEntity(it.sourceId, "folder", libraryFolderKey(it), libraryFolderKey(it)) }
            .distinctBy { it.sourceId to it.key }.forEach { save(it) }
        refreshVisibility()
        return excludedUris()
    }

    @Transaction
    suspend fun allowAgain(rule: LibraryExclusionEntity) {
        removeRule(rule.sourceId, rule.kind, rule.key)
        refreshVisibility()
    }
}
