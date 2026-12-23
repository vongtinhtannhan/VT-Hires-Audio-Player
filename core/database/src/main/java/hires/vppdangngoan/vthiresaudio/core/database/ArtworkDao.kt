package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtworkDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(artwork: ArtworkEntity): Long

    @Query("SELECT id FROM artwork WHERE uri = :uri LIMIT 1")
    suspend fun findIdByUri(uri: String): Long?

    @Update
    suspend fun updateStored(artwork: ArtworkEntity)

    @Transaction
    suspend fun upsert(artwork: ArtworkEntity): Long {
        // URI identifies shared image bytes. REPLACE would delete the earlier
        // primary key and leave every previously scanned song pointing at it.
        val existing = findIdByUri(artwork.uri)
        if (existing != null) {
            updateStored(artwork.copy(id = existing))
            return existing
        }
        val inserted = insertIfAbsent(artwork.copy(id = 0))
        if (inserted != -1L) return inserted
        val id = checkNotNull(findIdByUri(artwork.uri))
        updateStored(artwork.copy(id = id))
        return id
    }

    // Never copy a legacy full-size BLOB into CursorWindow. Current artwork is
    // file-backed; old rows safely return paths/metadata without crashing UI.
    @Query("SELECT id, uri, mimeType, NULL AS data, updatedAt, filePath, thumbnailPath FROM artwork WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): ArtworkEntity?

    // Observe the link as well as the image so repaired covers appear in an open queue.
    // Keep legacy image BLOBs out of CursorWindow, as in findById.
    @Query("SELECT a.id, a.uri, a.mimeType, NULL AS data, a.updatedAt, a.filePath, a.thumbnailPath FROM artwork AS a INNER JOIN tracks AS t ON t.artworkId = a.id WHERE t.uri = :trackUri LIMIT 1")
    fun observeForTrack(trackUri: String): Flow<ArtworkEntity?>

    @Query("SELECT t.uri AS trackUri, a.id AS artworkId, a.updatedAt, a.filePath, a.thumbnailPath FROM tracks AS t LEFT JOIN artwork AS a ON a.id = t.artworkId WHERE t.uri IN (:trackUris)")
    fun observeForTracks(trackUris: List<String>): Flow<List<TrackArtworkPaths>>

    @Query("SELECT filePath, thumbnailPath FROM artwork WHERE filePath IS NOT NULL OR thumbnailPath IS NOT NULL")
    suspend fun storedPaths(): List<ArtworkStoredPaths>

    /** Artwork rows used by one source, so a rescan can check cover files in one pass. */
    @Query("SELECT id, filePath, thumbnailPath, data IS NOT NULL AS hasData FROM artwork WHERE id IN (SELECT DISTINCT artworkId FROM tracks WHERE sourceId = :sourceId AND artworkId IS NOT NULL)")
    suspend fun filesForSource(sourceId: Long): List<ArtworkFileRef>
}

data class ArtworkFileRef(val id: Long, val filePath: String?, val thumbnailPath: String?, val hasData: Boolean = false) {
    /** True when the cover can still be shown, the same rule as [ArtworkFileStore.displayModel]. */
    fun isReadable(): Boolean = hasData || listOfNotNull(thumbnailPath, filePath).any { java.io.File(it).exists() }
}

data class ArtworkStoredPaths(val filePath: String?, val thumbnailPath: String?)

data class TrackArtworkPaths(val trackUri: String, val artworkId: Long?, val updatedAt: Long?, val filePath: String?, val thumbnailPath: String?)
