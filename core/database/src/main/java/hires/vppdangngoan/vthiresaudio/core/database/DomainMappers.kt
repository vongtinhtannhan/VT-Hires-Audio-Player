package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.Album
import hires.vppdangngoan.vthiresaudio.core.model.Artist
import hires.vppdangngoan.vthiresaudio.core.model.MusicSource
import hires.vppdangngoan.vthiresaudio.core.model.PlaybackHistory
import hires.vppdangngoan.vthiresaudio.core.model.Playlist
import hires.vppdangngoan.vthiresaudio.core.model.Track

/**
 * Biên dịch Entity (tầng DB) sang domain model (core:model) và ngược lại.
 *
 * UI và logic nghiệp vụ dùng kiểu trong core:model để tách khỏi Room;
 * chỉ tầng database + scanner/worker mới chạm tới *Entity.
 */
fun TrackEntity.asDomain(): Track = Track(
    id = id,
    sourceId = sourceId,
    uri = uri,
    title = title,
    albumId = albumId,
    artistId = artistId,
    artistName = artistName,
    albumArtist = albumArtist,
    genre = genre,
    year = year,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationMs = durationMs,
    codec = codec,
    bitrate = bitrate,
    sampleRate = sampleRate,
    bitDepth = bitDepth,
    channels = channels,
    fileSize = fileSize,
    artworkId = artworkId,
    lyricsId = lyricsId,
    dateAdded = dateAdded,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    isFavorite = isFavorite,
    favoriteAt = favoriteAt,
    modifiedAt = modifiedAt,
    scanGeneration = scanGeneration,
    folder = folder,
    qualityCategory = qualityCategory,
)

fun Track.toEntity(): TrackEntity = TrackEntity(
    id = id,
    sourceId = sourceId,
    uri = uri,
    title = title,
    albumId = albumId,
    artistId = artistId,
    artistName = artistName,
    albumArtist = albumArtist,
    genre = genre,
    year = year,
    trackNumber = trackNumber,
    discNumber = discNumber,
    durationMs = durationMs,
    codec = codec,
    bitrate = bitrate,
    sampleRate = sampleRate,
    bitDepth = bitDepth,
    channels = channels,
    fileSize = fileSize,
    artworkId = artworkId,
    lyricsId = lyricsId,
    dateAdded = dateAdded,
    lastPlayedAt = lastPlayedAt,
    playCount = playCount,
    isFavorite = isFavorite,
    favoriteAt = favoriteAt,
    modifiedAt = modifiedAt,
    scanGeneration = scanGeneration,
    folder = folder,
    qualityCategory = qualityCategory,
)

fun AlbumEntity.asDomain(): Album = Album(id = id, title = title, artistId = artistId, year = year)
fun Album.toEntity(): AlbumEntity = AlbumEntity(id = id, title = title, artistId = artistId, year = year)

fun ArtistEntity.asDomain(): Artist = Artist(id = id, name = name)
fun Artist.toEntity(): ArtistEntity = ArtistEntity(id = id, name = name)

fun MusicSourceEntity.asDomain(): MusicSource =
    MusicSource(id = id, name = name, type = type, rootUri = rootUri)
fun MusicSource.toEntity(): MusicSourceEntity =
    MusicSourceEntity(id = id, name = name, type = type, rootUri = rootUri)

fun PlaylistEntity.asDomain(): Playlist =
    Playlist(id = id, name = name, createdAt = createdAt, updatedAt = updatedAt)
fun Playlist.toEntity(): PlaylistEntity =
    PlaylistEntity(id = id, name = name, createdAt = createdAt, updatedAt = updatedAt)

fun PlaybackHistoryEntity.asDomain(): PlaybackHistory = PlaybackHistory(
    id = id,
    trackId = trackId,
    playedAt = playedAt,
    positionMs = positionMs,
    completed = completed,
    outputDevice = outputDevice,
)
fun PlaybackHistory.toEntity(): PlaybackHistoryEntity = PlaybackHistoryEntity(
    id = id,
    trackId = trackId,
    playedAt = playedAt,
    positionMs = positionMs,
    completed = completed,
    outputDevice = outputDevice,
)
