package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaybackHistoryDao {
    @Insert
    suspend fun insert(history: PlaybackHistoryEntity): Long

    @Query("UPDATE playback_history SET positionMs = MAX(positionMs, :positionMs), completed = CASE WHEN completed = 1 OR :completed = 1 THEN 1 ELSE 0 END WHERE id = :historyId")
    suspend fun updateProgress(historyId: Long, positionMs: Long, completed: Boolean)

    @Query("SELECT COUNT(*) FROM playback_history")
    fun observePlayCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(positionMs), 0) FROM playback_history")
    fun observeListeningTimeMs(): Flow<Long>

    @Query("SELECT tracks.title AS title, COUNT(playback_history.id) AS count FROM playback_history INNER JOIN tracks ON tracks.id = playback_history.trackId GROUP BY tracks.id ORDER BY count DESC LIMIT 10")
    fun observeTopTracks(): Flow<List<TopTrack>>

    @Query("SELECT strftime('%Y-%m-%d', playedAt / 1000, 'unixepoch', 'localtime') AS day, COUNT(*) AS plays, COALESCE(SUM(positionMs), 0) AS durationMs FROM playback_history GROUP BY day ORDER BY day DESC LIMIT 30")
    fun observeDailyListening(): Flow<List<DailyListening>>

    @Query("SELECT strftime('%Y-%m-%d', playedAt / 1000, 'unixepoch', 'localtime') AS day, COUNT(*) AS plays, COALESCE(SUM(positionMs), 0) AS durationMs FROM playback_history WHERE playedAt >= :sinceMs GROUP BY day ORDER BY day DESC")
    fun observeDailyListeningSince(sinceMs: Long): Flow<List<DailyListening>>

    @Query("""
        SELECT strftime('%Y-%m-%d', playedAt / 1000, 'unixepoch', 'localtime') AS day,
               COUNT(*) AS plays, COUNT(DISTINCT trackId) AS uniqueTracks,
               SUM(CASE WHEN completed = 1 THEN 1 ELSE 0 END) AS completed,
               COALESCE(SUM(CASE WHEN positionMs > 0 THEN positionMs ELSE 0 END), 0) AS progressMs
        FROM playback_history
        WHERE playedAt >= :startMs AND playedAt < :endMs
        GROUP BY day ORDER BY day ASC
    """)
    fun observeDailyHistory(startMs: Long, endMs: Long): Flow<List<DailyHistorySummary>>

    @Query("SELECT outputDevice AS device, COUNT(*) AS count FROM playback_history WHERE outputDevice IS NOT NULL GROUP BY outputDevice ORDER BY count DESC LIMIT 5")
    fun observeTopOutputDevices(): Flow<List<OutputDeviceCount>>

    /**
     * Share of recorded plays stopped before half the song. A play is recorded only after 30 s (or half
     * a short song), so quick skips are not in this figure: it is "left unfinished", not a skip rate.
     */
    @Query("SELECT CASE WHEN COUNT(*) = 0 THEN 0.0 ELSE CAST(SUM(CASE WHEN playback_history.positionMs < tracks.durationMs * 0.5 THEN 1 ELSE 0 END) AS REAL) / COUNT(*) END FROM playback_history INNER JOIN tracks ON tracks.id = playback_history.trackId WHERE tracks.durationMs IS NOT NULL")
    fun observeSkipRate(): Flow<Double>

    @Query("SELECT CASE WHEN COUNT(*) = 0 THEN 0.0 ELSE CAST(SUM(CASE WHEN playback_history.positionMs >= tracks.durationMs * 0.9 THEN 1 ELSE 0 END) AS REAL) / COUNT(*) END FROM playback_history INNER JOIN tracks ON tracks.id = playback_history.trackId WHERE tracks.durationMs IS NOT NULL")
    fun observeCompletionRate(): Flow<Double>
}

data class TopTrack(val title: String, val count: Int)
data class DailyListening(val day: String, val plays: Int, val durationMs: Long)
data class DailyHistorySummary(val day: String, val plays: Int, val uniqueTracks: Int, val completed: Int, val progressMs: Long)
data class OutputDeviceCount(val device: String, val count: Int)
