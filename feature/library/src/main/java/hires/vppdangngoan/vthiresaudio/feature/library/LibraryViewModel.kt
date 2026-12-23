package hires.vppdangngoan.vthiresaudio.feature.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.LibraryFolderRef
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.forDisplay
import hires.vppdangngoan.vthiresaudio.core.database.throttleLatest
import kotlinx.coroutines.flow.*

// Capture once per playback request so changing a filter cannot splice two queues.
data class LibraryFilter(val query: String, val source: String, val quality: String)
data class LibraryGroupResult(val kind: String, val filter: LibraryFilter, val rows: List<hires.vppdangngoan.vthiresaudio.core.database.LibraryGroup>)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MusicDatabaseProvider.get(application)
    private val dao = database.trackDao()
    val query = MutableStateFlow("")
    val source = MutableStateFlow("all")
    val quality = MutableStateFlow("all")
    val albums = database.libraryDao().observeAlbums()
    val playlists = database.playlistDao().observeAll()

    val filter = combine(query.debounce(200), source, quality) { text, selected, selectedQuality ->
        LibraryFilter(text.trim(), selected, selectedQuality)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), LibraryFilter("", "all", "all"))

    // Collected only by grouping tabs; SONGS uses Room paging and SQL aggregates.
    val groupKind = MutableStateFlow("folder")
    val groups = combine(filter, groupKind) { selected, kind -> selected to kind }
        .flatMapLatest { (selected, kind) -> dao.observeLibraryGroups(kind, selected.source, selected.quality, selected.query)
            .throttleLatest(750).map { rows ->
                val sources = if (kind == "folder") database.musicSourceDao().getAll().associate { it.id to it.name } else emptyMap()
                LibraryGroupResult(kind, selected, rows.forDisplay(kind, sources))
            }.flowOn(kotlinx.coroutines.Dispatchers.Default) }

    /** [key] is the folder group's key (source and path), not its display name. */
    suspend fun folderTracks(key: String, selected: LibraryFilter): List<TrackEntity> =
        LibraryFolderRef.parse(key)?.let { dao.filteredFolderTracks(it.sourceId, it.path, selected.source, selected.quality, selected.query) }.orEmpty()
    private val buckets = filter.flatMapLatest { dao.observeFilteredLetterBuckets(it.source, it.quality, it.query).throttleLatest(750) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)
    val filteredSongCount = buckets.map { rows -> rows.sumOf { it.count } }.distinctUntilChanged()
    val letterIndexes = buckets
        .map { buckets ->
            buildMap<Char, Int> {
                var offset = 0
                buckets.forEach { bucket ->
                    val letter = bucket.letter.first()
                    if (letter !in this) put(letter, offset)
                    offset += bucket.count
                }
            }
        }

    val pagedSongs = filter.flatMapLatest { selected ->
        Pager(PagingConfig(pageSize = 100, prefetchDistance = 50, initialLoadSize = 200,
            enablePlaceholders = true, maxSize = 600, jumpThreshold = 200)) {
            dao.pagingFilteredSongs(selected.source, selected.quality, selected.query)
        }.flow
    }.cachedIn(viewModelScope)

    // A single SELECT gives a consistent queue even if a scan commits during
    // preparation; OFFSET batches could skip or repeat tracks after an edit.
    suspend fun randomAlbumTracks(selected: LibraryFilter): List<TrackEntity> =
        dao.randomFilteredAlbumTracks(selected.source, selected.quality, selected.query)

    suspend fun playbackSeed(selected: LibraryFilter): List<TrackEntity> =
        dao.getFilteredPlaybackTracks(selected.source, selected.quality, selected.query)
}
