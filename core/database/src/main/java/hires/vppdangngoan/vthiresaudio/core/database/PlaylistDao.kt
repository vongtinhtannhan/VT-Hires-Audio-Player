package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("SELECT * FROM playlists ORDER BY nameSort, id")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY nameSort, id")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists ORDER BY nameSort, id LIMIT :limit OFFSET :offset")
    suspend fun getPage(limit: Int, offset: Int): List<PlaylistEntity>

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylistRow(playlistId: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deletePlaylistTracks(playlistId: Long)

    /** There is no foreign key, so the members are removed explicitly. */
    @Transaction
    suspend fun delete(playlistId: Long) {
        deletePlaylistTracks(playlistId)
        deletePlaylistRow(playlistId)
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId IN (:trackIds)")
    suspend fun removeTracksChunk(playlistId: Long, trackIds: List<Long>)

    /** One transaction, so observers refresh once. Chunked for SQLite's variable limit on old devices. */
    @Transaction
    suspend fun removeTracks(playlistId: Long, trackIds: Collection<Long>) {
        trackIds.distinct().chunked(500).forEach { removeTracksChunk(playlistId, it) }
    }

    @Query("UPDATE playlists SET name = :name, nameSort = :nameSort, updatedAt = :updatedAt WHERE id = :playlistId")
    suspend fun rename(playlistId: Long, name: String, updatedAt: Long = System.currentTimeMillis(), nameSort: String = hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey(name))

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrack(track: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: Long, trackId: Long)

    /** Song count and first cover of every playlist, for list rows that show nothing else. */
    @Query("SELECT id AS playlistId, " +
        "(SELECT COUNT(*) FROM playlist_tracks INNER JOIN library_tracks ON library_tracks.id = playlist_tracks.trackId WHERE playlist_tracks.playlistId = playlists.id) AS trackCount, " +
        "(SELECT library_tracks.artworkId FROM playlist_tracks INNER JOIN library_tracks ON library_tracks.id = playlist_tracks.trackId WHERE playlist_tracks.playlistId = playlists.id ORDER BY playlist_tracks.position LIMIT 1) AS artworkId " +
        "FROM playlists")
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playlist_tracks ON tracks.id = playlist_tracks.trackId WHERE playlist_tracks.playlistId = :playlistId ORDER BY playlist_tracks.position")
    fun observeTracks(playlistId: Long): Flow<List<TrackEntity>>

    @Query("SELECT tracks.* FROM library_tracks AS tracks INNER JOIN playlist_tracks ON tracks.id = playlist_tracks.trackId WHERE playlist_tracks.playlistId = :playlistId ORDER BY playlist_tracks.position LIMIT :limit OFFSET :offset")
    suspend fun getTracksPage(playlistId: Long, limit: Int, offset: Int): List<TrackEntity>

    @Query("SELECT tracks.uri FROM tracks INNER JOIN playlist_tracks ON tracks.id = playlist_tracks.trackId WHERE playlist_tracks.playlistId = :playlistId ORDER BY playlist_tracks.position")
    suspend fun getTrackUris(playlistId: Long): List<String>

    @Query("SELECT * FROM library_tracks AS tracks ORDER BY titleSort")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: Long): Int

    @Query("SELECT COUNT(*) FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun containsTrack(playlistId: Long, trackId: Long): Int

    /**
     * A playlist holds each song once (primary key playlistId + trackId). Adding a song that is already
     * there keeps its place instead of silently moving it to the end. Returns false in that case.
     */
    @Transaction
    suspend fun appendTrack(playlistId: Long, trackId: Long): Boolean {
        if (containsTrack(playlistId, trackId) > 0) return false
        addTrack(PlaylistTrackEntity(playlistId, trackId, nextPosition(playlistId)))
        return true
    }

    /** Like [appendTrack] for several songs, in order; returns how many were new to the playlist. */
    @Transaction
    suspend fun appendTracks(playlistId: Long, ids: List<Long>): Int {
        val present = trackIds(playlistId).toHashSet()
        val fresh = ids.distinct().filter { it !in present }
        var position = nextPosition(playlistId)
        fresh.forEach { addTrack(PlaylistTrackEntity(playlistId, it, position++)) }
        return fresh.size
    }

    /** Visible tracks as lightweight references, for matching imported playlists. */
    @Query("SELECT id, uri, title, artistName, albumArtist FROM library_tracks")
    suspend fun libraryTrackRefs(): List<LibraryTrackRef>

    /** Creates a playlist and its tracks (in order, no duplicates) in one transaction. */
    @Transaction
    suspend fun createWithTracks(name: String, trackIds: List<Long>): Long {
        val now = System.currentTimeMillis()
        val id = insert(PlaylistEntity(name = name, createdAt = now, updatedAt = now))
        trackIds.distinct().forEachIndexed { index, trackId -> addTrack(PlaylistTrackEntity(id, trackId, index)) }
        return id
    }

    @Query("SELECT trackId FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position")
    suspend fun trackIds(playlistId: Long): List<Long>

    @Query("SELECT playlist_tracks.trackId FROM playlist_tracks INNER JOIN library_tracks ON library_tracks.id = playlist_tracks.trackId WHERE playlistId = :playlistId ORDER BY position")
    suspend fun visibleTrackIds(playlistId: Long): List<Long>

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun setPosition(playlistId: Long, trackId: Long, position: Int)

    @Transaction
    suspend fun moveTrack(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val allIds = trackIds(playlistId)
        val ids = visibleTrackIds(playlistId).toMutableList()
        if (fromIndex !in ids.indices || toIndex !in ids.indices || fromIndex == toIndex) return
        ids.add(toIndex, ids.removeAt(fromIndex))
        val visible = ids.toHashSet()
        var next = 0
        // Hidden members keep their slots and membership when visible songs move.
        val reordered = allIds.map { trackId -> if (trackId in visible) ids[next++] else trackId }
        // Only the slots between the two ends of the move actually change.
        reordered.forEachIndexed { index, trackId ->
            if (trackId != allIds[index]) setPosition(playlistId, trackId, index)
        }
    }
}

data class PlaylistSummary(val playlistId: Long, val trackCount: Int, val artworkId: Long?)
