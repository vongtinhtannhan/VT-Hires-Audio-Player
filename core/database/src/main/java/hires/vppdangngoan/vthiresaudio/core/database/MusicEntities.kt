package hires.vppdangngoan.vthiresaudio.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

@Entity(tableName = "music_sources")
data class MusicSourceEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val type: String, val rootUri: String)

@Entity(tableName = "artists", indices = [Index(value = ["name"], unique = true)])
data class ArtistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** [MetadataText.sortKey] of the name; computed here so no caller can forget it. */
    @androidx.room.ColumnInfo(defaultValue = "''") val nameSort: String = MetadataText.sortKey(name),
)

@Entity(tableName = "albums", indices = [Index(value = ["title", "artistId"], unique = true)])
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val artistId: Long? = null,
    val year: Int? = null,
    /** [MetadataText.sortKey] of the title, for sorting and for finding songs by album name. */
    @androidx.room.ColumnInfo(defaultValue = "''") val titleSort: String = MetadataText.sortKey(title),
)

@Entity(tableName = "tracks", indices = [Index(value = ["sourceId", "uri"], unique = true), Index("uri"), Index(value = ["isExcluded", "titleSort"]), Index("albumId"), Index("artistId"), Index("artworkId"), Index("lyricsId"), Index("folderPath"), Index("scanGeneration"), Index("qualityCategory"),
    // Home: "most played", "recently added" / "unplayed" and the favourites preview.
    Index(value = ["isExcluded", "playCount", "lastPlayedAt"]), Index(value = ["isExcluded", "dateAdded"]), Index(value = ["isFavorite", "titleSort"])])
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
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
    @androidx.room.ColumnInfo(defaultValue = "0") val isExcluded: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val metadataEdited: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val metadataVersion: Int = 0,
    val sidecarFingerprint: String? = null,
    val originalMetadata: String? = null,
    val artistName: String? = null,
    /** [hires.vppdangngoan.vthiresaudio.core.model.MetadataText.sortKey] of the title; filled by [withSortKeys]. */
    @androidx.room.ColumnInfo(defaultValue = "''") val titleSort: String = "",
    /** Sort keys of title, artist, album artist, genre and year, for diacritic-insensitive search. */
    @androidx.room.ColumnInfo(defaultValue = "''") val searchKey: String = "",
    /** Folder inside the source, the key of folder groups and hide rules; see [folderPathFromUri]. */
    val folderPath: String? = null,
)

/** Staging table used by scanners. Keeping scan bookkeeping out of tracks avoids
 * firing the Track FTS update triggers for every unchanged audio file. */
@Entity(tableName = "scan_seen", primaryKeys = ["sourceId", "uri"], indices = [Index("generation")])
data class ScanSeenEntity(
    val sourceId: Long,
    val uri: String,
    val generation: Long,
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** [MetadataText.sortKey] of the name. */
    @androidx.room.ColumnInfo(defaultValue = "''") val nameSort: String = MetadataText.sortKey(name),
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"])
data class PlaylistTrackEntity(val playlistId: Long, val trackId: Long, val position: Int)

@Entity(tableName = "playback_history", indices = [Index(value = ["trackId", "playedAt"]), Index("playedAt")])
data class PlaybackHistoryEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val trackId: Long, val playedAt: Long, val positionMs: Long = 0, val completed: Boolean = false, val outputDevice: String? = null)

@Entity(tableName = "artwork", indices = [Index(value = ["uri"], unique = true)])
data class ArtworkEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val uri: String, val mimeType: String?, val data: ByteArray? = null, val updatedAt: Long = 0, val filePath: String? = null, val thumbnailPath: String? = null)

@Entity(tableName = "lyrics")
data class LyricsEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val uri: String, val content: String, val updatedAt: Long = 0)

@Entity(tableName = "lyrics_translations", primaryKeys = ["trackId", "language"])
data class LyricsTranslationEntity(val trackId: Long, val language: String, val content: String, val updatedAt: Long = 0)

