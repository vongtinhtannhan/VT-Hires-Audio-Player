package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.database.QueueTrack
import hires.vppdangngoan.vthiresaudio.core.database.SongSort
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity

/**
 * What follows [selected] when the song list becomes the queue. By title, a tapped song is followed
 * by its artist's other songs. In any other order the queue goes on down the list from the
 * tapped song and then wraps around, because that order is what the listener asked for.
 */
internal fun libraryQueueRest(songs: List<QueueTrack>, selected: TrackEntity, sort: SongSort, picked: Boolean): List<QueueTrack> {
    val rest = songs.filter { it.id != selected.id }
    if (!picked) return rest
    if (sort != SongSort.TITLE) {
        val at = songs.indexOfFirst { it.id == selected.id }
        return if (at < 0) rest else songs.drop(at + 1) + songs.take(at)
    }
    val (sameArtist, others) = rest.partition {
        (!it.albumArtist.isNullOrBlank() && it.albumArtist == selected.albumArtist) ||
            (it.artistId != null && it.artistId == selected.artistId)
    }
    return sameArtist + others
}
