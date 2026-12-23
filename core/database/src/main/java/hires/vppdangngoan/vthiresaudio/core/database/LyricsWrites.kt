package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.withTransaction

/*
 * Saves for bulk lyric work. The lookup or translation runs before the call, so the library write
 * gate is held for milliseconds, not for the hours a whole library can take. Both return false when
 * nothing was saved: the song is gone, or maintenance (restore, source removal) is running.
 */

suspend fun MusicDatabase.saveFoundLyrics(trackId: Long, uri: String, content: String): Boolean = LibraryMutationGate.writeUnlessMaintaining {
    withTransaction {
        if (trackDao().findById(trackId) == null) false
        else {
            trackDao().setLyricsId(trackId, lyricsDao().upsert(LyricsEntity(uri = uri, content = content, updatedAt = System.currentTimeMillis())))
            true
        }
    }
} == true

suspend fun MusicDatabase.saveTranslation(trackId: Long, language: String, content: String): Boolean = LibraryMutationGate.writeUnlessMaintaining {
    withTransaction {
        if (trackDao().findById(trackId) == null) false
        else { lyricsTranslationDao().upsert(LyricsTranslationEntity(trackId, language, content, System.currentTimeMillis())); true }
    }
} == true
