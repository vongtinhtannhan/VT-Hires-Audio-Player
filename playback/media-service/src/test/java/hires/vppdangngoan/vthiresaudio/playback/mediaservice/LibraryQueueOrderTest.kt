package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.database.QueueTrack
import hires.vppdangngoan.vthiresaudio.core.database.SongSort
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryQueueOrderTest {
    private fun song(id: Long, artist: Long) = QueueTrack(id, "u$id", "t$id", null, artist, null, null, null, "Lossy")
    private val songs = listOf(song(1, 7), song(2, 8), song(3, 7), song(4, 9))

    @Test fun titleOrderKeepsTheArtistFirstRule() {
        assertEquals(listOf(1L, 2L, 4L), libraryQueueRest(songs, songs[2].entity(), SongSort.TITLE, picked = true).map { it.id })
        assertEquals(listOf(2L, 3L, 4L), libraryQueueRest(songs, songs[0].entity(), SongSort.TITLE, picked = false).map { it.id })
    }

    @Test fun otherOrdersContinueFromTheTappedSongAndWrapAround() {
        assertEquals(listOf(4L, 1L, 2L), libraryQueueRest(songs, songs[2].entity(), SongSort.ADDED, picked = true).map { it.id })
    }

    @Test fun aSongThatLeftTheListInTheMeantimeKeepsTheListOrder() {
        assertEquals(listOf(1L, 2L, 3L, 4L), libraryQueueRest(songs, song(99, 1).entity(), SongSort.ADDED, picked = true).map { it.id })
    }
}
