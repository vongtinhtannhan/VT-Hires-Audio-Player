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

/** Rule written by a scan for ringtones and very short files; the user's own rules are "track" and "folder". */
const val SKIPPED_SOUND = "skipped"

/** Marks a skipped sound the user brought back: hides nothing, and stops later scans from hiding it again. */
const val KEPT_SOUND = "kept"

private const val EXCLUSION_MATCH_SQL = "EXISTS (SELECT 1 FROM library_exclusions e WHERE e.sourceId = tracks.sourceId AND ((e.kind IN ('track', '$SKIPPED_SOUND') AND e.`key` = tracks.uri) OR (e.kind = 'folder' AND e.`key` IN (tracks.folder, tracks.folderPath))))"

/** Display name of the track's folder; [libraryFolderPath] identifies it. */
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
        "track", SKIPPED_SOUND -> key == track.uri
        "folder" -> key == libraryFolderPath(track) || key == libraryFolderKey(track)
        else -> false
    }
}

@Dao
interface LibraryExclusionDao {
    /** The user's own rules, which a backup restores; the scan's own rules stay. */
    @Query("DELETE FROM library_exclusions WHERE kind IN ('track', 'folder')")
    suspend fun clearRules()
    @Query("SELECT * FROM library_exclusions WHERE kind != '$KEPT_SOUND' ORDER BY createdAt DESC, label")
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

    @Query("UPDATE tracks SET folder = CASE WHEN folder IS NULL OR TRIM(folder) = '' THEN :folder ELSE folder END, folderPath = COALESCE(folderPath, :folderPath) WHERE id = :trackId AND (folderPath IS NULL OR folder IS NULL OR TRIM(folder) = '')")
    suspend fun fillMissingFolder(trackId: Long, folder: String, folderPath: String)

    @Query("SELECT uri FROM tracks WHERE isExcluded = 1")
    suspend fun excludedUris(): List<String>

    @Transaction
    suspend fun excludeTrack(track: TrackEntity): List<String> {
        fillMissingFolder(track.id, libraryFolderKey(track), libraryFolderPath(track))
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
        tracks.forEach { fillMissingFolder(it.id, libraryFolderKey(it), libraryFolderPath(it)) }
        tracks.forEach { save(LibraryExclusionEntity(it.sourceId, "track", it.uri, it.title)) }
        refreshVisibility()
        return excludedUris()
    }

    @Transaction
    suspend fun excludeFolders(tracks: List<TrackEntity>): List<String> {
        tracks.forEach { fillMissingFolder(it.id, libraryFolderKey(it), libraryFolderPath(it)) }
        tracks.map { LibraryExclusionEntity(it.sourceId, "folder", libraryFolderPath(it), folderPathLabel(libraryFolderPath(it), libraryFolderKey(it))) }
            .distinctBy { it.sourceId to it.key }.forEach { save(it) }
        refreshVisibility()
        return excludedUris()
    }

    @Transaction
    suspend fun allowAgain(rule: LibraryExclusionEntity) {
        removeRule(rule.sourceId, rule.kind, rule.key)
        if (rule.kind == SKIPPED_SOUND) save(rule.copy(kind = KEPT_SOUND))
        refreshVisibility()
    }

    /** Songs a scan must never hide as "not music": favourites, playlist members and those brought back by the user. */
    @Query("SELECT uri FROM tracks WHERE sourceId = :sourceId AND (isFavorite = 1 OR id IN (SELECT trackId FROM playlist_tracks)) UNION SELECT `key` FROM library_exclusions WHERE sourceId = :sourceId AND kind = '$KEPT_SOUND'")
    suspend fun wantedUris(sourceId: Long): List<String>

    @Query("SELECT uri, title FROM tracks WHERE sourceId = :sourceId")
    suspend fun titlesOf(sourceId: Long): List<TrackTitle>

    @Query("SELECT `key` FROM library_exclusions WHERE sourceId = :sourceId AND kind = '$SKIPPED_SOUND'")
    suspend fun skippedSounds(sourceId: Long): List<String>

    /**
     * Makes [uris] the source's songs hidden as ringtones or very short files. Rows, history and
     * playlists stay; songs no longer in the list (or an empty list, when the option is off) show again.
     */
    @Transaction
    suspend fun hideSkippedSounds(sourceId: Long, uris: Set<String>) {
        val before = skippedSounds(sourceId).toSet()
        if (before.isEmpty() && uris.isEmpty()) return
        val hidden = uris - wantedUris(sourceId).toSet()
        if (hidden == before) return
        (before - hidden).forEach { removeRule(sourceId, SKIPPED_SOUND, it) }
        val titles = titlesOf(sourceId).associate { it.uri to it.title }
        (hidden - before).forEach { uri -> titles[uri]?.let { save(LibraryExclusionEntity(sourceId, SKIPPED_SOUND, uri, it)) } }
        refreshVisibility()
    }
}

data class TrackTitle(val uri: String, val title: String)
