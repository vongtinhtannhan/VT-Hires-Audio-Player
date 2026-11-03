package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class FakeTrackRepositoryTest {
    @Test
    fun upsertAndDeleteUpdateObservedTracks() = runTest {
        val repository = FakeTrackRepository()
        val track = Track(sourceId = 1, uri = "file:///song.flac", title = "Song")

        repository.upsert(track)
        assertEquals(listOf(track), repository.tracks.value)

        repository.delete(track.id)
        assertEquals(emptyList<Track>(), repository.tracks.value)
    }

    @Test
    fun searchFiltersByTitle() = runTest {
        val repository = FakeTrackRepository()
        repository.upsert(Track(id = 1, sourceId = 1, uri = "file:///a.flac", title = "Hello"))
        repository.upsert(Track(id = 2, sourceId = 1, uri = "file:///b.flac", title = "World"))

        assertEquals(listOf("Hello"), repository.search("hell").first().map { it.title })
    }
}

private class FakeTrackRepository : TrackRepository {
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    override fun observeTracks(): Flow<List<Track>> = tracks
    override fun observeAlbumTracks(albumId: Long): Flow<List<Track>> = MutableStateFlow(tracks.value.filter { it.albumId == albumId })
    override fun search(query: String): Flow<List<Track>> = MutableStateFlow(tracks.value.filter { it.title.contains(query, ignoreCase = true) })
    override suspend fun upsert(track: Track) { tracks.value = tracks.value.filterNot { it.id == track.id } + track }
    override suspend fun delete(trackId: Long) { tracks.value = tracks.value.filterNot { it.id == trackId } }
    override suspend fun removeMissingFromSource(sourceId: Long, existingUris: Collection<String>) {
        tracks.value = tracks.value.filter { it.sourceId != sourceId || it.uri in existingUris }
    }
}
