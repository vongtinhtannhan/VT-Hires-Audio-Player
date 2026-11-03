package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class DomainMappersTest {
    @Test
    fun trackEntityRoundTripPreservesAllFields() {
        val entity = TrackEntity(
            id = 7,
            sourceId = 3,
            uri = "navidrome://abc",
            title = "Test",
            albumId = 1,
            artistId = 2,
            albumArtist = "Artist",
            genre = "Jazz",
            year = 2024,
            trackNumber = 5,
            discNumber = 1,
            durationMs = 180_000,
            codec = "flac",
            bitrate = 3200,
            sampleRate = 96000,
            bitDepth = 24,
            channels = 2,
            fileSize = 42_000_000,
            artworkId = 9,
            lyricsId = 4,
            dateAdded = 123,
            lastPlayedAt = 456,
            playCount = 10,
            isFavorite = true,
            favoriteAt = 789,
            modifiedAt = 111,
            scanGeneration = 222,
            folder = "Music/Jazz",
            qualityCategory = "Hires",
        )
        val domain: Track = entity.asDomain()
        assertEquals(entity.title, domain.title)
        assertEquals(entity.qualityCategory, domain.qualityCategory)
        assertEquals(entity.favoriteAt, domain.favoriteAt)
        assertEquals(entity.scanGeneration, domain.scanGeneration)
        assertEquals(entity, domain.toEntity())
    }
}
