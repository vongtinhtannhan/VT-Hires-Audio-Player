package hires.vppdangngoan.vthiresaudio.feature.library

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sort
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import hires.vppdangngoan.vthiresaudio.core.database.*
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import hires.vppdangngoan.vthiresaudio.source.navidrome.enqueueNavidromeDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import androidx.paging.compose.itemContentType
import coil3.compose.AsyncImage
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.grid.*

private enum class LibraryTab { SONGS, PLAYLISTS, FOLDERS, ARTISTS, ALBUMS, GENRES, YEARS }
private val LibraryAccent: Color
    @Composable @androidx.compose.runtime.ReadOnlyComposable get() = MaterialTheme.colorScheme.primary
private val HiResGold = Color(0xFFF5C451)

@Composable
fun LibraryScreen(modifier: Modifier = Modifier, vietnamese: Boolean = true, navController: NavController? = null, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val db = remember { MusicDatabaseProvider.get(context) }
    val artworkDao = remember { db.artworkDao() }
    val ownedPlayer = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val player = playbackController ?: requireNotNull(ownedPlayer)
    val scope = rememberCoroutineScope()
    DisposableEffect(ownedPlayer) { onDispose { ownedPlayer?.release() } }
    val viewModel: LibraryViewModel = viewModel()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val source by viewModel.source.collectAsStateWithLifecycle()
    val quality by viewModel.quality.collectAsStateWithLifecycle()
    val sources by db.musicSourceDao().observeAll().collectAsStateWithLifecycle(emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val displayedFilter by viewModel.filter.collectAsStateWithLifecycle()
    val songCount by viewModel.filteredSongCount.collectAsStateWithLifecycle(0)
    val letterIndexes by viewModel.letterIndexes.collectAsStateWithLifecycle(emptyMap())
    val pagedSongs = if (tab == LibraryTab.SONGS.ordinal) viewModel.pagedSongs.collectAsLazyPagingItems() else null
    val grouping = tab != LibraryTab.SONGS.ordinal && tab != LibraryTab.PLAYLISTS.ordinal
    val requestedKind = when (LibraryTab.entries[tab]) {
        LibraryTab.ALBUMS -> "album"; LibraryTab.ARTISTS -> "artist"; LibraryTab.GENRES -> "genre"
        LibraryTab.YEARS -> "year"; else -> "folder"
    }
    LaunchedEffect(requestedKind) { viewModel.groupKind.value = requestedKind }
    val groupResult = if (grouping) viewModel.groups.collectAsStateWithLifecycle<LibraryGroupResult?>(null).value else null
    val loadedGroups = groupResult?.takeIf { it.kind == requestedKind && it.filter == displayedFilter }?.rows
    val groups = loadedGroups.orEmpty()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val sourceTypes = remember(sources) { sources.associate { it.id to it.type } }
    val sourcesInUse = remember(sources, source) { librarySourcesInUse(sources.map { it.type }, source) }
    var removal by remember { mutableStateOf<LibraryRemovalRequest?>(null) }
    var exclusionsOpen by remember { mutableStateOf(false) }
    fun excludeFolder(group: LibraryGroup) {
        val selected = displayedFilter
        scope.launch {
            val members = viewModel.folderTracks(group.groupKey.orEmpty(), selected)
            if (members.isNotEmpty()) removal = LibraryRemovalRequest(group.title ?: members.first().folder.orEmpty(), members, folder = true)
        }
    }
    fun openCollection(kind: String, name: String) {
        navController?.navigate("collection/$kind/${Uri.encode(name)}")
    }
    removal?.let { request ->
        LibraryRemovalDialog(request, vietnamese, onDismiss = { removal = null }) { uris ->
            player.removeQueueItemsByMediaId(uris.toHashSet())
        }
    }
    if (exclusionsOpen) LibraryExclusionsDialog(vietnamese, sources.associate { it.id to it.name }, onDismiss = { exclusionsOpen = false })
    fun playFiltered(selected: TrackEntity? = null, shuffle: Boolean = false) {
        val filter = displayedFilter
        player.playLibraryQueue(filter.source, selected?.uri.orEmpty(), shuffle, filter.quality, filter.query)
    }

    fun enqueue(track: TrackEntity, playNext: Boolean) {
        scope.launch {
            val item = withContext(Dispatchers.Default) {
                buildPlaybackQueue(context, listOf(track.asDomain()), 0).items.firstOrNull()
            } ?: return@launch
            if (playNext) player.playNext(item) else player.addToQueue(item)
        }
    }

    // Compact chrome: search and filters stay out of the way until asked for,
    // so the track list gets nearly the whole screen.
    var searchOpen by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    var showFilters by remember { mutableStateOf(false) }
    val filtersActive = quality != "all"
    // An album is played in disc/track order, so a shuffle mode left on would scramble it.
    val playAll: () -> Unit = {
        val filter = displayedFilter
        player.setShuffleEnabled(false)
        player.playPreparedQueue {
            val tracks = viewModel.randomAlbumTracks(filter)
            // Otherwise the empty queue is reported as an unreadable song / missing permission.
            check(tracks.isNotEmpty()) { if (vietnamese) "Không có album nào phù hợp với bộ lọc hiện tại." else "No album matches the current filter." }
            val queue = buildPlaybackQueue(context, tracks.map { it.asDomain() }, 0)
            queue.items to queue.startIndex
        }
    }
    val shuffleAll: () -> Unit = { playFiltered(shuffle = true) }
    val summary = libraryFilterSummary(vietnamese, songCount, quality)
    val selectSource: (String) -> Unit = { viewModel.source.value = it }
    val closeSearch: () -> Unit = { viewModel.query.value = ""; searchOpen = false }
    if (showFilters) LibraryFilterSheet(vietnamese, quality, onQuality = { viewModel.quality.value = it }, onDismiss = { showFilters = false })

    Column(modifier.fillMaxSize()) {
        val labels = if (vietnamese) listOf("Bài hát", "Playlist", "Thư mục", "Nghệ sĩ", "Album", "Thể loại", "Năm") else listOf("Songs", "Playlists", "Folders", "Artists", "Albums", "Genres", "Years")

        if (isLandscape) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryTitle(vietnamese, source, sourcesInUse, summary, compact = true, onSource = selectSource)
                if (searchOpen) {
                    SearchField(query, { viewModel.query.value = it }, vietnamese, Modifier.weight(1f), compact = true, autoFocus = true, onClose = closeSearch)
                } else {
                    ScrollableTabRow(tab, modifier = Modifier.weight(1f).height(44.dp), edgePadding = 8.dp, containerColor = Color.Transparent, contentColor = LibraryAccent, divider = {}) {
                        labels.forEachIndexed { index, label -> Tab(tab == index, { tab = index }, text = { Text(label, color = if (tab == index) LibraryAccent else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium) }) }
                    }
                }
                if (LibraryTab.entries[tab] == LibraryTab.SONGS && !searchOpen) {
                    IconButton(playAll, enabled = songCount > 0) { Icon(Icons.Default.Album, if (vietnamese) "Phát album ngẫu nhiên" else "Play a random album", tint = LibraryAccent) }
                    IconButton(shuffleAll, enabled = songCount > 0) { Icon(Icons.Default.Shuffle, if (vietnamese) "Trộn 688 bài ngẫu nhiên" else "Shuffle 688 random songs", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                LibraryActions(vietnamese, searchOpen, filtersActive, onSearch = { if (searchOpen) closeSearch() else searchOpen = true }, onFilters = { showFilters = true }, nav = navController, openPlaylists = { tab = LibraryTab.PLAYLISTS.ordinal }, onExclusions = { exclusionsOpen = true })
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.fillMaxSize()) {
                    when (LibraryTab.entries[tab]) {
                        LibraryTab.SONGS -> AlphabetSongsList(requireNotNull(pagedSongs), letterIndexes, artworkDao, vietnamese, isLandscape,
                            onPlayAll = {},
                            onShuffle = {},
                            onTrack = { playFiltered(it) },
                            onFavorite = { track -> scope.launch { db.trackDao().setFavorite(track.id, !track.isFavorite) } },
                            onDownload = { track -> scope.launch { enqueueNavidromeDownload(context, track.uri.removePrefix("navidrome://"), track.title, track.artistName ?: track.albumArtist) } },
                            onPlayNext = { enqueue(it, true) },
                            onAddToQueue = { enqueue(it, false) },
                        onExclude = { removal = LibraryRemovalRequest(it.title, listOf(it), folder = false) },
                        )
                        LibraryTab.PLAYLISTS -> PlaylistLibraryContent(player, Modifier.fillMaxSize(), navController)
                        LibraryTab.FOLDERS -> GroupList(groups, artworkDao, Icons.Default.Folder, isLandscape, onExclude = { excludeFolder(it) }, vietnamese = vietnamese) { name -> navController?.navigate("collection/folder/${Uri.encode(name.orEmpty())}") }
                        LibraryTab.ARTISTS -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese) { openCollection(if (it == null) "artist_unknown" else "artist", it ?: unknown(vietnamese, "artist")) }
                        LibraryTab.ALBUMS -> AlbumGrid(groups, artworkDao) { openCollection("album_id", it.toString()) }
                        LibraryTab.GENRES -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese, unknownKind = "genre") { openCollection(if (it == null) "genre_unknown" else "genre", it ?: unknown(vietnamese, "genre")) }
                        LibraryTab.YEARS -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese, unknownKind = "year") { openCollection(if (it == null) "year_unknown" else "year", it ?: unknown(vietnamese, "year")) }
                    }
                    val initialLoading = grouping && loadedGroups == null
                    androidx.compose.animation.AnimatedVisibility(
    visible = initialLoading,
    enter = androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(400)),
    exit = androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(400))
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = LibraryAccent, strokeWidth = 4.dp)
            Text(if (vietnamese) "Đang tải thư viện…" else "Loading library…", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryTitle(vietnamese, source, sourcesInUse, summary, compact = false, onSource = selectSource, modifier = Modifier.weight(1f))
                LibraryActions(vietnamese, searchOpen, filtersActive, onSearch = { if (searchOpen) closeSearch() else searchOpen = true }, onFilters = { showFilters = true }, nav = navController, openPlaylists = { tab = LibraryTab.PLAYLISTS.ordinal }, onExclusions = { exclusionsOpen = true })
            }
            androidx.compose.animation.AnimatedVisibility(searchOpen) {
                SearchField(query, { viewModel.query.value = it }, vietnamese, autoFocus = true, onClose = closeSearch)
            }
            ScrollableTabRow(tab, modifier = Modifier.height(42.dp), edgePadding = 12.dp, containerColor = Color.Transparent, contentColor = LibraryAccent, divider = {}) {
                labels.forEachIndexed { index, label -> Tab(tab == index, { tab = index }, text = {
                    Text(label, color = if (tab == index) LibraryAccent else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium)
                }) }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (LibraryTab.entries[tab]) {
                    LibraryTab.SONGS -> AlphabetSongsList(requireNotNull(pagedSongs), letterIndexes, artworkDao, vietnamese, isLandscape,
                        onPlayAll = playAll,
                        onShuffle = shuffleAll,
                        onTrack = { playFiltered(it) },
                        onFavorite = { track -> scope.launch { db.trackDao().setFavorite(track.id, !track.isFavorite) } },
                        onDownload = { track -> scope.launch { enqueueNavidromeDownload(context, track.uri.removePrefix("navidrome://"), track.title, track.artistName ?: track.albumArtist) } },
                        onPlayNext = { enqueue(it, true) },
                        onAddToQueue = { enqueue(it, false) },
                        onExclude = { removal = LibraryRemovalRequest(it.title, listOf(it), folder = false) },
                    )
                    LibraryTab.PLAYLISTS -> PlaylistLibraryContent(player, Modifier.fillMaxSize(), navController)
                    LibraryTab.FOLDERS -> GroupList(groups, artworkDao, Icons.Default.Folder, isLandscape, onExclude = { excludeFolder(it) }, vietnamese = vietnamese) { name -> navController?.navigate("collection/folder/${Uri.encode(name.orEmpty())}") }
                    LibraryTab.ARTISTS -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese) { openCollection(if (it == null) "artist_unknown" else "artist", it ?: unknown(vietnamese, "artist")) }
                    LibraryTab.ALBUMS -> AlbumGrid(groups, artworkDao) { openCollection("album_id", it.toString()) }
                    LibraryTab.GENRES -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese, unknownKind = "genre") { openCollection(if (it == null) "genre_unknown" else "genre", it ?: unknown(vietnamese, "genre")) }
                    LibraryTab.YEARS -> GroupList(groups, artworkDao, landscape = isLandscape, vietnamese = vietnamese, unknownKind = "year") { openCollection(if (it == null) "year_unknown" else "year", it ?: unknown(vietnamese, "year")) }
                }
                val initialLoading = grouping && loadedGroups == null
                androidx.compose.animation.AnimatedVisibility(
    visible = initialLoading,
    enter = androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(400)),
    exit = androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(400))
) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.82f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CircularProgressIndicator(color = LibraryAccent, strokeWidth = 4.dp)
            Text(if (vietnamese) "Đang tải thư viện…" else "Loading library…", color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
            }
        }
    }
}

internal val LibrarySources = listOf("all", "local", "navidrome", "smb", "webdav")

/** Kinds of source the user has added; the selected one stays so it can always be switched away from. */
internal fun librarySourcesInUse(types: Collection<String>, selected: String): List<String> =
    LibrarySources.filter { key -> key == "all" || key == selected || types.any { it.equals(key, ignoreCase = true) } }

/** The title doubles as the source switch: "Library" (all), On device, Navidrome, SMB or WebDAV. */
@Composable private fun LibraryTitle(vi: Boolean, source: String, sources: List<String>, summary: String, compact: Boolean, onSource: (String) -> Unit, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    val title = if (source == "all") (if (vi) "Thư viện" else "Library") else sourceLabel(vi, source)
    val switchLabel = if (vi) "Đổi nguồn thư viện" else "Change library source"
    Column(modifier.padding(end = 8.dp)) {
        Box {
            Row(
                Modifier.clip(RoundedCornerShape(12.dp))
                    .clickable(onClickLabel = switchLabel) { menu = true }
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium, color = if (source == "all") MaterialTheme.colorScheme.onBackground else LibraryAccent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Icon(Icons.Default.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(menu, { menu = false }) {
                sources.forEach { key ->
                    val label = if (key == "all") (if (vi) "Thư viện (Tất cả)" else "Library (All)") else sourceLabel(vi, key)
                    DropdownMenuItem(
                        text = { Text(label, fontWeight = if (key == source) FontWeight.Bold else FontWeight.Normal, color = if (key == source) LibraryAccent else MaterialTheme.colorScheme.onSurface) },
                        onClick = { menu = false; onSource(key) },
                        leadingIcon = { Icon(sourceIcon(key), null, tint = if (key == source) LibraryAccent else MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingIcon = { if (key == source) Icon(Icons.Default.Check, null, tint = LibraryAccent) },
                    )
                }
            }
        }
        Text(summary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun sourceIcon(key: String): ImageVector = when (key) {
    "local" -> Icons.Default.PhoneAndroid
    "navidrome" -> Icons.Default.Cloud
    "smb", "webdav" -> Icons.Default.Dns
    else -> Icons.Default.LibraryMusic
}

/** Search toggle, filter (dot when active) and an overflow menu for rarely used actions. */
@Composable private fun LibraryActions(vi: Boolean, searchOpen: Boolean, filtersActive: Boolean, onSearch: () -> Unit, onFilters: () -> Unit, nav: NavController?, openPlaylists: () -> Unit, onExclusions: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    IconButton(onSearch) { Icon(if (searchOpen) Icons.Outlined.Clear else Icons.Outlined.Search, if (vi) "Tìm kiếm" else "Search", tint = if (searchOpen) LibraryAccent else MaterialTheme.colorScheme.onSurface) }
    IconButton(onFilters) {
        BadgedBox(badge = { if (filtersActive) Badge(containerColor = LibraryAccent) }) {
            Icon(Icons.Default.FilterList, if (vi) "Bộ lọc" else "Filters", tint = if (filtersActive) LibraryAccent else MaterialTheme.colorScheme.onSurface)
        }
    }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, if (vi) "Thêm" else "More", tint = MaterialTheme.colorScheme.onSurface) }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text(if (vi) "Quét & cập nhật thư viện" else "Scan & update library") }, { menu = false; nav?.navigate("settings-library") }, leadingIcon = { Icon(Icons.Default.Refresh, null) })
            DropdownMenuItem({ Text(if (vi) "Playlist mới" else "New playlist") }, { menu = false; openPlaylists() }, leadingIcon = { Icon(Icons.Default.Add, null) })
            DropdownMenuItem({ Text(if (vi) "Mục đã loại" else "Excluded items") }, { menu = false; onExclusions() }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) })
            DropdownMenuItem({ Text(if (vi) "Cài đặt" else "Settings") }, { menu = false; nav?.navigate("settings") }, leadingIcon = { Icon(Icons.Default.Settings, null) })
        }
    }
}

private fun libraryFilterSummary(vi: Boolean, count: Int, quality: String): String {
    val parts = mutableListOf(if (vi) "$count bài hát" else "$count songs")
    if (quality != "all") parts += qualityLabel(vi, quality)
    return parts.joinToString(" · ")
}

internal fun sourceLabel(vi: Boolean, key: String) = when (key) {
    "all" -> if (vi) "Tất cả" else "All"
    "local" -> if (vi) "Trên máy" else "Local"
    "navidrome" -> "Navidrome"
    "smb" -> "SMB"
    "webdav" -> "WebDAV"
    else -> key.replaceFirstChar { it.uppercase() }
}

private fun qualityLabel(vi: Boolean, key: String) = when (key) {
    "all" -> if (vi) "Mọi chất lượng" else "All quality"
    "hires" -> "Hi-Res"
    "lossless" -> "Lossless"
    "lossy" -> "Lossy"
    else -> key
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LibraryFilterSheet(vi: Boolean, quality: String, onQuality: (String) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (vi) "Phân loại nhạc" else "Music type", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                if (quality != "all") TextButton({ onQuality("all") }) { Text(if (vi) "Đặt lại" else "Reset") }
            }
            Text(if (vi) "CHẤT LƯỢNG" else "QUALITY", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            FilterOptionRow(listOf("all", "hires", "lossless", "lossy").map { it to qualityLabel(vi, it) }, quality, onQuality)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun FilterOptionRow(options: List<Pair<String, String>>, selected: String, select: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) ->
            FilterChip(selected = selected == key, onClick = { select(key) }, label = { Text(label) }, shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = LibraryAccent.copy(alpha = .18f), selectedLabelColor = LibraryAccent, labelColor = MaterialTheme.colorScheme.onSurfaceVariant),
                border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected == key, borderColor = MaterialTheme.colorScheme.outlineVariant, selectedBorderColor = LibraryAccent.copy(alpha = .5f)))
        }
    }
}

@Composable private fun SearchField(value: String, change: (String) -> Unit, vi: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), compact: Boolean = false, autoFocus: Boolean = false, onClose: (() -> Unit)? = null) {
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    // No max height: an OutlinedTextField needs its 56 dp minimum, and capping it cut the typed text in half.
    OutlinedTextField(value, change, modifier.padding(horizontal = if (compact) 6.dp else 16.dp, vertical = if (compact) 0.dp else 4.dp).focusRequester(focusRequester),
        placeholder = { Text(if (vi) "Tìm bài hát, nghệ sĩ, album…" else "Search songs, artists, albums…") },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = { if (value.isNotEmpty()) IconButton({ change("") }) { Icon(Icons.Outlined.Clear, null) } else if (onClose != null) IconButton(onClose) { Icon(Icons.Outlined.Clear, null) } },
        singleLine = true, shape = RoundedCornerShape(28.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface, focusedBorderColor = LibraryAccent, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f),
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedLeadingIconColor = LibraryAccent, unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant))
}

@Composable private fun ActionButton(icon: ImageVector, label: String, enabled: Boolean, modifier: Modifier, click: () -> Unit) {
    val tonal = icon == Icons.Default.Shuffle
    // Narrower side padding so "Album ngẫu nhiên" fits a phone-width button; ellipsis if it still cannot.
    val padding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
    if (tonal) FilledTonalButton(click, modifier.heightIn(min = 42.dp), enabled = enabled, shape = CircleShape, contentPadding = padding, colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface)) { Icon(icon, null); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge) }
    else Button(click, modifier.heightIn(min = 42.dp), enabled = enabled, shape = CircleShape, contentPadding = padding) { Icon(icon, null); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge) }
}

@Composable private fun TrackRow(track: TrackEntity, artworkDao: ArtworkDao, click: () -> Unit, favorite: () -> Unit, download: () -> Unit, playNext: () -> Unit = {}, addToQueue: () -> Unit = {}, onExclude: (() -> Unit)? = null, vietnamese: Boolean = true) {
    var menu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(track.artworkId, artworkDao, 50.dp, RoundedCornerShape(12.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(track.artistName ?: track.albumArtist, formatLabel(track.codec)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (isHiRes(track)) Surface(color = HiResGold.copy(.14f), shape = CircleShape, border = androidx.compose.foundation.BorderStroke(1.dp, HiResGold.copy(.5f))) { Text("HI-RES", Modifier.padding(horizontal = 7.dp, vertical = 2.dp), color = HiResGold, style = MaterialTheme.typography.labelSmall) }
        Text(duration(track.durationMs), Modifier.padding(start = 9.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Box { IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, if (vietnamese) "Tùy chọn bài hát ${track.title}" else "Song options ${track.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            DropdownMenu(menu, { menu = false }) {
                val vi = vietnamese
                DropdownMenuItem({ Text(if (vi) "Phát tiếp theo" else "Play next") }, { menu = false; playNext() }, leadingIcon = { Icon(Icons.Default.PlayArrow, null) })
                DropdownMenuItem({ Text(if (vi) "Thêm vào hàng đợi" else "Add to queue") }, { menu = false; addToQueue() }, leadingIcon = { Icon(Icons.Default.QueueMusic, null) })
                DropdownMenuItem({ Text(if (track.isFavorite) (if (vi) "Bỏ yêu thích" else "Remove from favorites") else (if (vi) "Yêu thích" else "Add to favorites")) }, { menu = false; favorite() }, leadingIcon = { Icon(Icons.Default.Favorite, null) })
                DropdownMenuItem({ Text(if (vi) "Thêm vào danh sách phát" else "Add to playlist") }, { menu = false; showAddToPlaylist = true }, leadingIcon = { Icon(Icons.Default.QueueMusic, null) })
                if (onExclude != null) DropdownMenuItem({ Text(if (vi) "Loại khỏi thư viện" else "Exclude from library") }, { menu = false; onExclude() }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) })
                if (track.uri.startsWith("navidrome://")) {
                    // Checked off the main thread: it touches the download cache on disk.
                    val context = LocalContext.current
                    val cached by produceState<Boolean?>(null, track.uri) {
                        value = withContext(Dispatchers.IO) { NavidromeDownloadManager(context).cachedFile(track.uri.removePrefix("navidrome://")) != null }
                    }
                    if (cached == false) DropdownMenuItem({ Text(if (vi) "Tải về" else "Download") }, { menu = false; download() })
                }
            }
        }
    }

    if (showAddToPlaylist) {
        val context = LocalContext.current
        val db = remember(context) { MusicDatabaseProvider.get(context) }
        val playlists by db.playlistDao().observeAll().collectAsStateWithLifecycle(emptyList())
        val scope = rememberCoroutineScope()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAddToPlaylist = false },
            title = { Text(if (vietnamese) "Thêm vào danh sách phát" else "Add to playlist") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        Text(playlist.name, Modifier.fillMaxWidth().clickable {
                            scope.launch {
                                db.playlistDao().appendTrack(playlist.id, track.id)
                                showAddToPlaylist = false
                            }
                        }.padding(16.dp))
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showAddToPlaylist = false }) { Text(if (vietnamese) "Đóng" else "Close") } }
        )
    }
}

@Composable private fun PlaylistList(names: List<String>, vi: Boolean, open: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { CollectionRow(if (vi) "Yêu thích" else "Favorites", null, null, Icons.Default.Favorite, open) }
        items(names, key = { it }) { CollectionRow(it, null, null, Icons.Default.QueueMusic, open) }
        item { Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(20.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Add, null, tint = LibraryAccent); Spacer(Modifier.width(15.dp)); Text(if (vi) "Playlist mới" else "New playlist", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) } }
    }
}

@Composable private fun GroupList(groups: List<LibraryGroup>, artworkDao: ArtworkDao, fallback: ImageVector? = null, landscape: Boolean = false, onExclude: ((LibraryGroup) -> Unit)? = null, vietnamese: Boolean = true, unknownKind: String = "artist", click: (String?) -> Unit) {
    fun name(group: LibraryGroup) = group.title ?: group.groupKey ?: unknown(vietnamese, unknownKind)
    if (landscape) {
        LazyVerticalGrid(GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(groups, key = { it.groupKey?.let { key -> "value:$key" } ?: "null:" }) { group ->
                val name = name(group)
                CollectionRow(name, group.count, group.artworkId, fallback, { click(group.groupKey) }, artworkDao, onExclude?.let { action -> { action(group) } }, vietnamese)
            }
        }
    } else LazyColumn(Modifier.fillMaxSize()) {
        items(groups, key = { it.groupKey?.let { key -> "value:$key" } ?: "null:" }) { group ->
            val name = name(group)
            CollectionRow(name, group.count, group.artworkId, fallback, { click(group.groupKey) }, artworkDao, onExclude?.let { action -> { action(group) } }, vietnamese)
        }
    }
}

@Composable private fun CollectionRow(name: String, count: Int?, artworkId: Long?, fallback: ImageVector?, click: () -> Unit, artworkDao: ArtworkDao? = null, onExclude: (() -> Unit)? = null, vietnamese: Boolean = true) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (artworkDao != null && fallback == null) Artwork(artworkId, artworkDao, 54.dp, CircleShape)
        else Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(LibraryAccent.copy(.22f), MaterialTheme.colorScheme.tertiary.copy(.12f)))).border(1.dp, LibraryAccent.copy(.2f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Icon(fallback ?: Icons.Default.Album, null, tint = LibraryAccent) }
        Column(Modifier.weight(1f).padding(start = 14.dp)) { Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis); count?.let { Text(if (vietnamese) "$it bài hát" else if (it == 1) "1 song" else "$it songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
        if (onExclude == null) Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, if (vietnamese) "Tùy chọn thư mục $name" else "Folder options $name") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text(if (vietnamese) "Loại khỏi thư viện" else "Exclude from library") }, { menu = false; onExclude() }, leadingIcon = { Icon(Icons.Default.VisibilityOff, null) })
                }
            }
        }
    }
}

@Composable private fun AlbumGrid(albums: List<LibraryGroup>, artworkDao: ArtworkDao, click: (Long) -> Unit) {
    LazyVerticalGrid(GridCells.Adaptive(154.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        items(albums, key = { requireNotNull(it.albumId) }, contentType = { "album" }) { album ->
            Column(Modifier.clip(RoundedCornerShape(20.dp)).clickable { click(requireNotNull(album.albumId)) }) {
                Box(Modifier.fillMaxWidth().shadow(8.dp, RoundedCornerShape(18.dp), spotColor = Color.Black.copy(alpha = .4f))) {
                    Artwork(album.artworkId, artworkDao, 154.dp, RoundedCornerShape(18.dp), Modifier.fillMaxWidth())
                    Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = .10f), RoundedCornerShape(18.dp)))
                }
                Text(album.title.orEmpty(), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(album.subtitle.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable private fun EmptyState(vi: Boolean) { Column(Modifier.fillMaxWidth().padding(48.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text("♫", style = MaterialTheme.typography.displayMedium, color = LibraryAccent); Text(if (vi) "Chưa có bài hát phù hợp" else "No matching songs", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface); Text(if (vi) "Thêm hoặc quét thư mục trong Cài đặt" else "Add or scan folders in Settings", color = MaterialTheme.colorScheme.onSurfaceVariant) } }

private fun unknown(vi: Boolean, kind: String) = if (vi) when (kind) { "artist" -> "Nghệ sĩ không rõ"; "genre" -> "Không rõ thể loại"; else -> "Không rõ năm" } else "Unknown $kind"
private fun formatLabel(codec: String?) = codec.orEmpty().substringAfterLast('/').substringAfterLast('.').uppercase().ifBlank { "UNKNOWN" }
private fun duration(ms: Long?) = ms?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--"
/** The same category the Hi-Res filter and the automatic playlist use. */
internal fun isHiRes(track: TrackEntity) = track.qualityCategory == "Hires"

@Composable private fun Artwork(id: Long?, dao: ArtworkDao, size: Dp, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp), modifier: Modifier = Modifier) {
    val model by produceState(hires.vppdangngoan.vthiresaudio.core.database.ArtworkModels.cached(id), id) {
        value = hires.vppdangngoan.vthiresaudio.core.database.ArtworkModels.load(dao, id)
    }
    if (model != null) AsyncImage(model = model, contentDescription = "Album artwork", modifier = modifier.then(Modifier.size(size)).clip(shape), contentScale = ContentScale.Crop)
    else Box(modifier.then(Modifier.size(size)).clip(shape).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))), contentAlignment = Alignment.Center) { Text("♫", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.headlineSmall) }
}

@Composable
private fun AlphabetSongsList(
    songs: LazyPagingItems<TrackEntity>,
    letterIndexes: Map<Char, Int>,
    artworkDao: ArtworkDao,
    vi: Boolean,
    landscape: Boolean,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit,
    onTrack: (TrackEntity) -> Unit,
    onFavorite: (TrackEntity) -> Unit,
    onDownload: (TrackEntity) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onExclude: (TrackEntity) -> Unit,
) {
    if (songs.itemCount == 0) {
        when (songs.loadState.refresh) {
            is androidx.paging.LoadState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            is androidx.paging.LoadState.Error -> TextButton({ songs.retry() }) { Text(if (vi) "Tải lại thư viện" else "Retry library") }
            else -> EmptyState(vi)
        }
        return
    }

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ#"
    var draggingLetter by remember { mutableStateOf<Char?>(null) }

    val currentLetterIndexes by rememberUpdatedState(letterIndexes)

    val AlphabetScroller = @Composable {
        Column(
            modifier = Modifier
                .width(28.dp)
                .fillMaxHeight()
                .padding(vertical = 16.dp)
                .pointerInput(landscape) {
                    detectVerticalDragGestures(
                        onDragStart = { offset ->
                            val y = offset.y
                            val letterHeight = size.height / alphabet.length.toFloat()
                            val index = (y / letterHeight).toInt().coerceIn(0, alphabet.length - 1)
                            val char = alphabet[index]
                            draggingLetter = char
                            currentLetterIndexes[char]?.let { targetIndex ->
                                scope.launch {
                                    if (targetIndex < songs.itemCount) {
                                        if (landscape) gridState.scrollToItem(targetIndex) else listState.scrollToItem(targetIndex + 1)
                                    }
                                }
                            }
                        },
                        onDragEnd = { draggingLetter = null },
                        onDragCancel = { draggingLetter = null }
                    ) { change, _ ->
                        val y = change.position.y
                        val letterHeight = size.height / alphabet.length.toFloat()
                        val index = (y / letterHeight).toInt().coerceIn(0, alphabet.length - 1)
                        val char = alphabet[index]
                        draggingLetter = char
                        currentLetterIndexes[char]?.let { targetIndex ->
                            scope.launch {
                                    if (targetIndex < songs.itemCount) {
                                        if (landscape) gridState.scrollToItem(targetIndex) else listState.scrollToItem(targetIndex + 1)
                                    }
                                }
                        }
                    }
                },
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            alphabet.forEach { char ->
                val hasMatch = currentLetterIndexes.containsKey(char)
                Text(
                    text = char.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = if (hasMatch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = hasMatch) {
                            currentLetterIndexes[char]?.let { targetIndex ->
                                scope.launch {
                                    if (targetIndex < songs.itemCount) {
                                        if (landscape) gridState.scrollToItem(targetIndex) else listState.scrollToItem(targetIndex + 1)
                                    }
                                }
                            }
                        }
                )
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (landscape) {
            Row(Modifier.fillMaxSize()) {
                AlphabetScroller()
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(320.dp),
                    state = gridState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 16.dp, top = 8.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(songs.itemCount, key = songs.itemKey { it.id }, contentType = songs.itemContentType { "song" }) { index ->
                        val track = songs[index]
                        if (track == null) Box(Modifier.fillMaxWidth().height(74.dp)) else TrackRow(track, artworkDao, { onTrack(track) }, { onFavorite(track) }, { onDownload(track) }, { onPlayNext(track) }, { onAddToQueue(track) }, onExclude = { onExclude(track) }, vietnamese = vi)
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxSize()) {
                AlphabetScroller()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 4.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionButton(Icons.Default.Album, if (vi) "Album ngẫu nhiên" else "Random album", songs.itemCount > 0, Modifier.weight(1.25f), onPlayAll)
                            ActionButton(Icons.Default.Shuffle, if (vi) "Trộn bài" else "Shuffle", songs.itemCount > 0, Modifier.weight(1f), onShuffle)
                        }
                    }
                    items(songs.itemCount, key = songs.itemKey { it.id }, contentType = songs.itemContentType { "song" }) { index ->
                        val track = songs[index]
                        if (track == null) Box(Modifier.fillMaxWidth().height(74.dp)) else TrackRow(track, artworkDao, { onTrack(track) }, { onFavorite(track) }, { onDownload(track) }, { onPlayNext(track) }, { onAddToQueue(track) }, onExclude = { onExclude(track) }, vietnamese = vi)
                    }
                }
            }
        }

        // Large Letter Overlay
        if (draggingLetter != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(120.dp)
                        .shadow(16.dp, RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = draggingLetter.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
