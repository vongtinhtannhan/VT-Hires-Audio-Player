package hires.vppdangngoan.vthiresaudio.core.database

import kotlinx.coroutines.ensureActive
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LyricsTranslationDao {
    @Query("SELECT lyrics_translations.* FROM lyrics_translations INNER JOIN tracks ON tracks.id = lyrics_translations.trackId WHERE tracks.uri = :uri AND LOWER(language) = LOWER(:language) LIMIT 1")
    fun observeForUri(uri: String, language: String): kotlinx.coroutines.flow.Flow<LyricsTranslationEntity?>

    /** Download/translate before touching persisted translations. */
    suspend fun replaceAfterSuccess(trackId: Long, language: String, translate: suspend () -> String) {
        val content = translate()
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        upsert(LyricsTranslationEntity(trackId, language, content, System.currentTimeMillis()))
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(translation: LyricsTranslationEntity)

    @Query("SELECT * FROM lyrics_translations WHERE trackId = :trackId LIMIT 1")
    suspend fun findByTrackId(trackId: Long): LyricsTranslationEntity?

    @Query("SELECT * FROM lyrics_translations WHERE trackId = :trackId AND LOWER(language) = LOWER(:language) LIMIT 1")
    suspend fun findByTrackIdAndLanguage(trackId: Long, language: String): LyricsTranslationEntity?

    @Query("DELETE FROM lyrics_translations WHERE trackId = :trackId")
    suspend fun deleteByTrackId(trackId: Long)

    @Query("DELETE FROM lyrics_translations WHERE trackId = :trackId AND LOWER(language) = LOWER(:language)")
    suspend fun deleteByTrackIdAndLanguage(trackId: Long, language: String)
}
