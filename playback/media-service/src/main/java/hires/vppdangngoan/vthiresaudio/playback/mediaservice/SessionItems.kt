package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.common.MediaItem
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity

internal suspend fun resolveLibraryMediaItems(
    database: MusicDatabase,
    items: List<MediaItem>,
    artworkUri: (TrackEntity) -> Uri? = { null },
): List<MediaItem> {
    val tracks = items.map { it.mediaId }.distinct().chunked(500)
        .flatMap { database.trackDao().findByUris(it) }.associateBy { it.uri }
    return items.map { item ->
        val track = tracks[item.mediaId] ?: throw IllegalArgumentException("Media ID is not available in the library")
        item.buildUpon().setUri(track.uri).setMediaMetadata(item.mediaMetadata.buildUpon()
            .setTitle(track.title).setArtist(track.artistName ?: track.albumArtist).setGenre(track.genre)
            .setArtworkUri(artworkUri(track) ?: item.mediaMetadata.artworkUri)
            .setIsPlayable(true).setIsBrowsable(false).build()).build().withQueueIdentity()
    }
}
