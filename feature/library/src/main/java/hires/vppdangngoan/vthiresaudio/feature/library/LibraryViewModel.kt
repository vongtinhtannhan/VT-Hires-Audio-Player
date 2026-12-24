package hires.vppdangngoan.vthiresaudio.feature.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.cachedIn
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.LibraryFolderRef
import hires.vppdangngoan.vthiresaudio.core.database.SongSort
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.forDisplay
import hires.vppdangngoan.vthiresaudio.core.database.throttleLatest
import kotlinx.coroutines.flow.*

// Capture once per playback request so changing a filter cannot splice two queues.
data class LibraryFilter(val query: String, val source: String, val quality: String, val sort: SongSort = SongSort.TITLE) {
    /** Which songs are meant, whatever their order. */
    val songs get() = copy(sort = SongSort.TITLE)
}
/** Songs ticked in the list, in tap order; they count only while [filter] is the one on screen. */
data class SongSelection(val filter: LibraryFilter, val ids: List<Long>)
data class LibraryGroupResult(val kind: String, val filter: LibraryFilter, val rows: List<hires.vppdangngoan.vthiresaudio.core.database.LibraryGroup>)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class, kotlinx.coroutines.FlowPreview::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MusicDatabaseProvider.get(application)
    private val dao = database.trackDao()
    val query = MutableStateFlow("")
    val source = MutableStateFlow("all")
    val quality = MutableStateFlow("all")
    private val preferences = application.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE)
    val sort = MutableStateFlow(SongSort.from(preferences.getString("library_sort", null)))
    val selection = MutableStateFlow(SongSelection(LibraryFilter("", "all", "all"), emptyList()))

    fun sortBy(order: SongSort) {
        sort.value = order
        preferences.edit().putString("library_sort", order.key).apply()
    }

    val albums = database.libraryDao().observeAlbums()
    val playlists = database.playlistDao().observeAll()

    val filter = combine(query.debounce(200), source, quality, sort) { text, selected, selectedQuality, order ->
        LibraryFilter(text.trim(), selected, selectedQuality, order)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(0), LibraryFilter("", "all", "all", sort.value))
    private val songFilter = filter.map { it.songs }.distinctUntilChanged()

    // Collected only by grouping tabs; SONGS uses Room paging and SQL aggregates.
    val groupKind = MutableStateFlow("folder")
    val groups = combine(songFilter, groupKind) { selected, kind -> selected to kind }
        .flatMapLatest { (selected, kind) -> dao.observeLibraryGroups(kind, selected.source, selected.quality, selected.query)
            .throttleLatest(750).map { rows ->
                val sources = if (kind == "folder") database.musicSourceDao().getAll().associate { it.id to it.name } else emptyMap()
                LibraryGroupResult(kind, selected, rows.forDisplay(kind, sources))
            }.flowOn(kotlinx.coroutines.Dispatchers.Default) }

    /** [key] is the folder group's key (source and path), not its display name. */
    suspend fun folderTracks(key: String, selected: LibraryFilter): List<TrackEntity> =
        LibraryFolderRef.parse(key)?.let { dao.filteredFolderTracks(it.sourceId, it.path, selected.source, selected.quality, selected.query) }.orEmpty()
    private val buckets = songFilter.flatMapLatest { dao.observeFilteredLetterBuckets(it.source, it.quality, it.query).throttleLatest(750) }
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
            dao.pagingSortedSongs(selected.sort, selected.source, selected.quality, selected.query)
        }.flow
    }.cachedIn(viewModelScope)

    // A single SELECT gives a consistent queue even if a scan commits during
    // preparation; OFFSET batches could skip or repeat tracks after an edit.
    suspend fun randomAlbumTracks(selected: LibraryFilter): List<TrackEntity> =
        dao.randomFilteredAlbumTracks(selected.source, selected.quality, selected.query)

    suspend fun playbackSeed(selected: LibraryFilter): List<TrackEntity> =
        dao.getFilteredPlaybackTracks(selected.source, selected.quality, selected.query)

    suspend fun allIds(selected: LibraryFilter): List<Long> =
        dao.filteredIds(selected.sort, selected.source, selected.quality, selected.query)
}
