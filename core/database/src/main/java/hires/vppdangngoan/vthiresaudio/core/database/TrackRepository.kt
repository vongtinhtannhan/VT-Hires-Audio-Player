package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * API chuẩn cho dữ liệu track, phơi domain model (core:model) thay vì Room entity.
 * UI/ViewModel dùng interface này để dễ mock trong test.
 */
interface TrackRepository {
    fun observeTracks(): Flow<List<Track>>
    fun observeAlbumTracks(albumId: Long): Flow<List<Track>>
    fun search(query: String): Flow<List<Track>>
    suspend fun upsert(track: Track)
    suspend fun delete(trackId: Long)
    suspend fun removeMissingFromSource(sourceId: Long, existingUris: Collection<String>)
}

class RoomTrackRepository(private val dao: TrackDao) : TrackRepository {
    override fun observeTracks(): Flow<List<Track>> = dao.observeAll().map { list -> list.map { it.asDomain() } }
    override fun observeAlbumTracks(albumId: Long): Flow<List<Track>> =
        dao.observeByAlbum(albumId).map { list -> list.map { it.asDomain() } }
    override fun search(query: String): Flow<List<Track>> = dao.search(query).map { list -> list.map { it.asDomain() } }
    override suspend fun upsert(track: Track) { dao.upsert(track.toEntity()) }
    override suspend fun delete(trackId: Long) { dao.deleteById(trackId) }
    override suspend fun removeMissingFromSource(sourceId: Long, existingUris: Collection<String>) {
        if (existingUris.isEmpty()) dao.deleteAllForSource(sourceId)
        else dao.deleteMissingForSource(sourceId, existingUris.toList())
    }
}
