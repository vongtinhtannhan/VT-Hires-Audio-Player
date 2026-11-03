package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MusicSourceDao {
    @Query("SELECT * FROM music_sources ORDER BY id")
    suspend fun getAll(): List<MusicSourceEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: MusicSourceEntity): Long

    @Query("SELECT * FROM music_sources ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<MusicSourceEntity>>

    @Query("SELECT * FROM music_sources WHERE rootUri = :rootUri LIMIT 1")
    suspend fun findByUri(rootUri: String): MusicSourceEntity?

    @Query("SELECT * FROM music_sources WHERE id = :sourceId LIMIT 1")
    suspend fun findById(sourceId: Long): MusicSourceEntity?

    @Query("SELECT COUNT(*) FROM tracks WHERE sourceId = :sourceId AND isExcluded = 0")
    fun observeTrackCount(sourceId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM tracks WHERE sourceId = :sourceId")
    suspend fun countTracks(sourceId: Long): Int

    @Query("DELETE FROM playlist_tracks WHERE trackId IN (SELECT id FROM tracks WHERE sourceId = :sourceId)")
    suspend fun deletePlaylistLinks(sourceId: Long)

    @Query("DELETE FROM playback_history WHERE trackId IN (SELECT id FROM tracks WHERE sourceId = :sourceId)")
    suspend fun deleteHistory(sourceId: Long)

    @Query("DELETE FROM lyrics_translations WHERE trackId IN (SELECT id FROM tracks WHERE sourceId = :sourceId)")
    suspend fun deleteTranslations(sourceId: Long)

    @Query("DELETE FROM tracks WHERE sourceId = :sourceId")
    suspend fun deleteTracks(sourceId: Long)

    @Query("DELETE FROM music_sources WHERE id = :sourceId")
    suspend fun deleteSource(sourceId: Long)

    @Query("DELETE FROM albums WHERE id NOT IN (SELECT DISTINCT albumId FROM tracks WHERE albumId IS NOT NULL)")
    suspend fun deleteOrphanAlbums()

    @Query("DELETE FROM artists WHERE id NOT IN (SELECT DISTINCT artistId FROM tracks WHERE artistId IS NOT NULL UNION SELECT artistId FROM albums WHERE artistId IS NOT NULL)")
    suspend fun deleteOrphanArtists()

    @Query("DELETE FROM artwork WHERE id NOT IN (SELECT DISTINCT artworkId FROM tracks WHERE artworkId IS NOT NULL)")
    suspend fun deleteOrphanArtwork()

    @Query("DELETE FROM lyrics WHERE id NOT IN (SELECT DISTINCT lyricsId FROM tracks WHERE lyricsId IS NOT NULL)")
    suspend fun deleteOrphanLyrics()

    @Query("DELETE FROM playback_history WHERE trackId NOT IN (SELECT id FROM tracks)")
    suspend fun deleteOrphanHistory()

    @Query("DELETE FROM playlist_tracks WHERE trackId NOT IN (SELECT id FROM tracks)")
    suspend fun deleteOrphanPlaylistLinks()

    @Query("DELETE FROM lyrics_translations WHERE trackId NOT IN (SELECT id FROM tracks)")
    suspend fun deleteOrphanTranslations()

    @Transaction
    suspend fun cleanupOrphans() {
        deleteOrphanAlbums()
        deleteOrphanArtists()
        deleteOrphanArtwork()
        deleteOrphanLyrics()
        deleteOrphanHistory()
        deleteOrphanPlaylistLinks()
        deleteOrphanTranslations()
    }

    @Transaction
    suspend fun removeSourceAndLibrary(sourceId: Long) {
        deletePlaylistLinks(sourceId)
        deleteHistory(sourceId)
        deleteTranslations(sourceId)
        deleteTracks(sourceId)
        deleteSource(sourceId)
        cleanupOrphans()
    }
}
