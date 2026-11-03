package hires.vppdangngoan.vthiresaudio.feature.library

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import hires.vppdangngoan.vthiresaudio.core.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class PlaybackQueue(val items: List<MediaItem>, val startIndex: Int)

/** Builds the full queue without opening every local file before playback. */
suspend fun buildPlaybackQueue(context: Context, tracks: List<Track>, selectedIndex: Int): PlaybackQueue {
    if (tracks.isEmpty()) return PlaybackQueue(emptyList(), 0)
    val selected = selectedIndex.coerceIn(tracks.indices)
    // A ContentProvider open is a disk/Binder round trip. Probing the whole
    // library makes one tap wait for hundreds of unrelated files. Check only
    // the requested song; PlaybackDataSource opens each other URI on demand.
    val readable = withContext(Dispatchers.IO) {
        isReadablePlaybackUri(context, tracks[selected].uri)
    }
    if (!readable) return PlaybackQueue(emptyList(), 0)
    val items = tracks.map { track ->
        currentCoroutineContext().ensureActive()
        MediaItem.Builder()
            .setMediaId(track.uri)
            .setUri(track.uri)
            .apply { mimeTypeFor(track.codec)?.let { setMimeType(it) } }
            // Artwork is loaded only for the current item by PlaybackController.
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artistName ?: track.albumArtist)
                    .setGenre(track.genre)
                    .setSubtitle(
                        listOfNotNull(
                            track.codec?.uppercase(),
                            track.bitDepth?.let { "${it}-bit" },
                            track.sampleRate?.let { "${it / 1000f} kHz" },
                        ).joinToString(" · ").ifBlank { track.qualityCategory },
                    )
                    .build(),
            )
            .build()
    }
    return PlaybackQueue(items, selected)
}

private fun mimeTypeFor(codec: String?): String? = when (codec?.uppercase()) {
    "M4A", "MP4", "AAC", "ALAC" -> MimeTypes.AUDIO_MP4
    "MP3" -> MimeTypes.AUDIO_MPEG
    "OGG", "OGA", "OPUS" -> MimeTypes.AUDIO_OGG
    "FLAC" -> MimeTypes.AUDIO_FLAC
    else -> null
}
