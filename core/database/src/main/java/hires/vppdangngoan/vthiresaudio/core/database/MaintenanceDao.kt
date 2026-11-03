package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Insert
import androidx.room.OnConflictStrategy

data class HistoryBackupRow(val trackUri: String, val playedAt: Long, val positionMs: Long, val completed: Boolean, val outputDevice: String?)
data class LyricsBackupRow(val trackUri: String, val content: String)
data class TranslationBackupRow(val trackUri: String, val language: String, val content: String)
data class PlaylistBackupRow(val playlistId: Long, val trackUri: String, val position: Int)

@Dao
interface MaintenanceDao {
    @Query("SELECT playlist_tracks.playlistId, tracks.uri AS trackUri, playlist_tracks.position FROM playlist_tracks INNER JOIN tracks ON tracks.id = playlist_tracks.trackId ORDER BY playlistId, position")
    suspend fun playlistBackup(): List<PlaylistBackupRow>

    @Query("UPDATE tracks SET isFavorite = 1, favoriteAt = :changedAt WHERE id IN (:ids)")
    suspend fun favoriteBatch(ids: List<Long>, changedAt: Long)

    @Insert suspend fun insertHistoryBatch(entries: List<PlaybackHistoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlaylistBatch(entries: List<PlaylistTrackEntity>)
    @Query("DELETE FROM playback_history") suspend fun clearHistory()
    @Query("UPDATE tracks SET isFavorite = 0, favoriteAt = NULL") suspend fun clearFavorites()
    @Query("DELETE FROM playlist_tracks") suspend fun clearPlaylistTracks()
    @Query("DELETE FROM playlists") suspend fun clearPlaylists()
    @Query("UPDATE tracks SET lyricsId = NULL") suspend fun unlinkLyrics()
    @Query("DELETE FROM lyrics") suspend fun clearLyrics()
    @Query("DELETE FROM lyrics_translations") suspend fun clearTranslations()
    @Query("UPDATE tracks SET artworkId = NULL") suspend fun unlinkArtwork()
    @Query("DELETE FROM artwork") suspend fun clearArtwork()
    @Query("SELECT uri FROM tracks WHERE isFavorite = 1") suspend fun favoriteTrackUris(): List<String>
    @Query("SELECT tracks.uri AS trackUri, playback_history.playedAt, playback_history.positionMs, playback_history.completed, playback_history.outputDevice FROM playback_history INNER JOIN tracks ON tracks.id = playback_history.trackId ORDER BY playback_history.playedAt") suspend fun historyBackup(): List<HistoryBackupRow>
    @Query("SELECT tracks.uri AS trackUri, lyrics.content FROM tracks INNER JOIN lyrics ON lyrics.id = tracks.lyricsId") suspend fun lyricsBackup(): List<LyricsBackupRow>
    @Query("SELECT tracks.uri AS trackUri, lyrics_translations.language, lyrics_translations.content FROM lyrics_translations INNER JOIN tracks ON tracks.id = lyrics_translations.trackId") suspend fun translationsBackup(): List<TranslationBackupRow>
    @Query("SELECT COALESCE(SUM(LENGTH(data)), 0) FROM artwork") suspend fun artworkBytes(): Long
    @Query("SELECT COUNT(*) FROM artwork") suspend fun artworkCount(): Int
    @Query("SELECT COALESCE(SUM(LENGTH(content)), 0) FROM lyrics") suspend fun lyricsBytes(): Long
    @Query("SELECT COUNT(*) FROM lyrics") suspend fun lyricsCount(): Int
    @Query("SELECT COUNT(*) FROM lyrics_translations") suspend fun translationCount(): Int
    @Query("SELECT COUNT(*) FROM playback_history") suspend fun historyCount(): Int
    @Query("SELECT COUNT(*) FROM playlists") suspend fun playlistCount(): Int
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertHistory(entity: PlaybackHistoryEntity)
}
