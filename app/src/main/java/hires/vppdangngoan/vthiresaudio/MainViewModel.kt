package hires.vppdangngoan.vthiresaudio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkDao
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceDao
import hires.vppdangngoan.vthiresaudio.core.database.TrackDao
import hires.vppdangngoan.vthiresaudio.core.database.asDomain
import hires.vppdangngoan.vthiresaudio.core.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val trackDao: TrackDao,
    private val artworkDao: ArtworkDao,
    val musicSourceDao: MusicSourceDao
) : ViewModel() {

    private val collectionQuery = MutableStateFlow<Pair<String, String>?>(null)

    // Phơi domain model (core:model) thay vì Room entity: UI chỉ phụ thuộc tầng domain.
    // Các truy vấn collection chuyên biệt chưa có trong TrackRepository.
    @OptIn(ExperimentalCoroutinesApi::class)
    val collectionTracks: StateFlow<List<Track>> = collectionQuery
        .flatMapLatest { query ->
            if (query == null) return@flatMapLatest flowOf(emptyList())
            val (kind, value) = query
            when (kind) {
                "album" -> trackDao.observeByAlbumTitle(value)
                "album_id" -> value.toLongOrNull()?.let(trackDao::observeByAlbum) ?: flowOf(emptyList())
                "artist" -> trackDao.observeByArtist(value)
                "artist_unknown" -> trackDao.observeUnknownArtist(value)
                "genre" -> trackDao.observeByGenre(value)
                "genre_unknown" -> trackDao.observeUnknownGenre(value)
                "year" -> value.toIntOrNull()?.let { trackDao.observeByYear(it) } ?: flowOf(emptyList())
                "year_unknown" -> trackDao.observeUnknownYear()
                "folder" -> trackDao.observeByFolder(value)
                else -> flowOf(emptyList())
            }
        }
        .map { entities -> entities.map { it.asDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    suspend fun loadArtworkBytes(artworkId: Long?): ByteArray? {
        if (artworkId == null) return null
        return withContext(Dispatchers.IO) {
            val entity = artworkDao.findById(artworkId)
            ArtworkFileStore.thumbnailBytes(entity)
        }
    }

    fun setCollectionQuery(kind: String, value: String) {
        collectionQuery.value = kind to value
    }
}
