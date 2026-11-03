package hires.vppdangngoan.vthiresaudio.core.model

data class Track(
    val id: Long = 0,
    val sourceId: Long,
    val uri: String,
    val title: String,
    val albumId: Long? = null,
    val artistId: Long? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val year: Int? = null,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val durationMs: Long? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
    val fileSize: Long? = null,
    val artworkId: Long? = null,
    val lyricsId: Long? = null,
    val dateAdded: Long = 0,
    val lastPlayedAt: Long? = null,
    val playCount: Int = 0,
    val isFavorite: Boolean = false,
    val favoriteAt: Long? = null,
    val modifiedAt: Long = 0,
    val scanGeneration: Long = 0,
    val folder: String? = null,
    val qualityCategory: String = "Unknown",
    val artistName: String? = null,
)

data class Album(val id: Long = 0, val title: String, val artistId: Long? = null, val year: Int? = null)
data class Artist(val id: Long = 0, val name: String)
data class MusicSource(val id: Long = 0, val name: String, val type: String, val rootUri: String)
data class Playlist(val id: Long = 0, val name: String, val createdAt: Long = 0, val updatedAt: Long = 0)
data class PlaybackHistory(val id: Long = 0, val trackId: Long, val playedAt: Long, val positionMs: Long = 0, val completed: Boolean = false, val outputDevice: String? = null)
