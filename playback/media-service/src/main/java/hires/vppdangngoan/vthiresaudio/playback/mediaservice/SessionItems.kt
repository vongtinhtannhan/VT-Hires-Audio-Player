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

/** Extra player buttons for car screens and the media notification. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal fun sessionButtons(context: android.content.Context, favorite: Boolean, shuffle: Boolean, favoriteAction: String, shuffleAction: String): List<androidx.media3.session.CommandButton> {
    fun button(icon: Int, action: String, vi: String, en: String) = androidx.media3.session.CommandButton.Builder(icon)
        .setDisplayName(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, vi, en))
        .setSessionCommand(androidx.media3.session.SessionCommand(action, android.os.Bundle.EMPTY))
        .setSlots(androidx.media3.session.CommandButton.SLOT_OVERFLOW)
        .build()
    return listOf(
        if (favorite) button(androidx.media3.session.CommandButton.ICON_HEART_FILLED, favoriteAction, "Bỏ yêu thích", "Remove from favorites")
        else button(androidx.media3.session.CommandButton.ICON_HEART_UNFILLED, favoriteAction, "Yêu thích", "Add to favorites"),
        if (shuffle) button(androidx.media3.session.CommandButton.ICON_SHUFFLE_ON, shuffleAction, "Tắt phát ngẫu nhiên", "Turn shuffle off")
        else button(androidx.media3.session.CommandButton.ICON_SHUFFLE_OFF, shuffleAction, "Phát ngẫu nhiên", "Shuffle"),
    )
}
