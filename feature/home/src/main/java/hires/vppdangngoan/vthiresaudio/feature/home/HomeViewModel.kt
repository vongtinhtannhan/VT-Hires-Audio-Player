package hires.vppdangngoan.vthiresaudio.feature.home

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.LibraryCategoryStats
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.throttleLatest
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val database = MusicDatabaseProvider.get(application)
    private val trackDao = database.trackDao()
    private val libraryDao = database.libraryDao()
    private val artworkDao = database.artworkDao()
    
    val mostPlayed = trackDao.observeMostPlayed().throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recentlyAdded = trackDao.observeRecentlyAdded().throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recentlyPlayed = trackDao.observeHistoryPreview(50).throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val unplayed = trackDao.observeUnplayed().throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val recentlyAddedAlbums = libraryDao.observeRecentlyAddedAlbums(20).throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val favorites = trackDao.observeFavoritePreview(50).throttleLatest(THROTTLE_MS).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    
    private val prefs = application.getSharedPreferences("home_stats_cache", Context.MODE_PRIVATE)
    
    private val _categoryStats = MutableStateFlow<List<LibraryCategoryStats>>(emptyList())
    val categoryStats: StateFlow<List<LibraryCategoryStats>> = _categoryStats.asStateFlow()

    init {
        loadCachedStats()
        viewModelScope.launch {
            _categoryStats.subscriptionCount.map { it > 0 }.distinctUntilChanged().collectLatest { observed ->
            if (observed) libraryDao.observeCategoryStats().throttleLatest(THROTTLE_MS).collectLatest { stats ->
                _categoryStats.value = stats
                val serialized = stats.joinToString(";") {
                    "${it.category}|${it.sizeBytes ?: 0}|${it.trackCount}|${it.albumCount}|${it.playCount ?: 0}"
                }
                prefs.edit().putString("stats", serialized).apply()
            }
            }
        }
    }

    private fun loadCachedStats() {
        val cached = prefs.getString("stats", null) ?: return
        try {
            val list = cached.split(";").mapNotNull { item ->
                if (item.isBlank()) return@mapNotNull null
                val parts = item.split("|")
                if (parts.size >= 5) {
                    LibraryCategoryStats(
                        category = parts[0],
                        sizeBytes = parts[1].toLongOrNull(),
                        trackCount = parts[2].toIntOrNull() ?: 0,
                        albumCount = parts[3].toIntOrNull() ?: 0,
                        playCount = parts[4].toIntOrNull()
                    )
                } else null
            }
            _categoryStats.value = list
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(getApplication(), "home-stats", e)
        }
    }

    fun refreshStats() {
        viewModelScope.launch {
            val stats = libraryDao.getCategoryStats()
            _categoryStats.value = stats
            
            // Save to cache
            val serialized = stats.joinToString(";") { 
                "${it.category}|${it.sizeBytes ?: 0}|${it.trackCount}|${it.albumCount}|${it.playCount ?: 0}" 
            }
            prefs.edit().putString("stats", serialized).apply()
        }
    }

    fun observeTrack(uri: String?): kotlinx.coroutines.flow.Flow<TrackEntity?> =
        uri?.let { trackDao.observeByUri(it) } ?: kotlinx.coroutines.flow.flowOf(null)

    suspend fun tracksForAlbum(albumId: Long): List<TrackEntity> = trackDao.getByAlbumId(albumId)

    suspend fun artworkForId(id: Long?): ArtworkEntity? = id?.let { artworkDao.findById(it) }

    private companion object { const val THROTTLE_MS = 750L }
}
