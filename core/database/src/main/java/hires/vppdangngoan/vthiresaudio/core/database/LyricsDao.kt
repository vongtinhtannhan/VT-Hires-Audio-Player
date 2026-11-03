package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LyricsDao {
    @Query("SELECT lyrics.content FROM lyrics INNER JOIN tracks ON tracks.lyricsId = lyrics.id WHERE tracks.uri = :uri LIMIT 1")
    fun observeContent(uri: String): kotlinx.coroutines.flow.Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(lyrics: LyricsEntity): Long

    @Query("SELECT * FROM lyrics WHERE id = :id LIMIT 1")
    suspend fun findById(id: Long): LyricsEntity?

    @Query("DELETE FROM lyrics WHERE id = :id")
    suspend fun deleteById(id: Long)
}
