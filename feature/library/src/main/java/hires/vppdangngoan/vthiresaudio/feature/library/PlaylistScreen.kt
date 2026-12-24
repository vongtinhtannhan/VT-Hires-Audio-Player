package hires.vppdangngoan.vthiresaudio.feature.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import android.content.res.Configuration
import hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.M3u8
import hires.vppdangngoan.vthiresaudio.core.database.PlaylistEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkModels
import hires.vppdangngoan.vthiresaudio.core.database.AutoPlaylistSummary
import hires.vppdangngoan.vthiresaudio.core.database.asDomain
import hires.vppdangngoan.vthiresaudio.feature.player.tr
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import androidx.compose.foundation.lazy.grid.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistLibraryContent(playbackController: PlaybackController, modifier: Modifier = Modifier, navController: androidx.navigation.NavController? = null) {
    val context = LocalContext.current
    val database = remember { MusicDatabaseProvider.get(context) }
    val dao = database.playlistDao()
    val trackDao = database.trackDao()

    val playlists by dao.observeAll().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    val vi = remember { hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.isVietnamese(context) }
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val message = importM3u8(context, uri, vi)
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    val playlistSummaryRows by remember(dao) { dao.observeSummaries() }.collectAsStateWithLifecycle(emptyList())
    val playlistSummaries = remember(playlistSummaryRows) { playlistSummaryRows.associateBy { it.playlistId } }
    val mostPlayed by trackDao.observeMostPlayed().collectAsStateWithLifecycle(emptyList())
    val recentlyAdded by trackDao.observeRecentlyAdded().collectAsStateWithLifecycle(emptyList())
    // Rows only show a count and one cover, so aggregate in SQL instead of loading whole groups.
    val summaries by trackDao.observeAutoPlaylistSummaries().collectAsStateWithLifecycle(emptyList())
    fun summary(key: String) = summaries.firstOrNull { it.groupKey == key } ?: AutoPlaylistSummary(key, 0, null)
    val favorites = summary("favorites")
    val hires = summary("Hires")
    val lossless = summary("Lossless")
    val lossy = summary("Lossy")



    // List View
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(tr("Tên playlist mới", "New playlist name")) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        dao.insert(PlaylistEntity(name = name.trim(), createdAt = now, updatedAt = now))
                        name = ""
                    }
                },
                modifier = Modifier.padding(top = 8.dp).height(52.dp),
                shape = CircleShape,
            ) {
                Icon(Icons.Default.Add, contentDescription = tr("Tạo playlist", "Create playlist"))
            }
        }

        TextButton(onClick = { importLauncher.launch(arrayOf("*/*")) }, Modifier.padding(horizontal = 8.dp)) {
            Text(if (vi) "Nhập playlist từ file M3U8" else "Import playlist from M3U8 file")
        }

        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

        if (isLandscape) {
            androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
                columns = androidx.compose.foundation.lazy.grid.GridCells.Adaptive(400.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(tr("TỰ ĐỘNG", "AUTOMATIC"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                item { AutoPlaylistRow(tr("Nghe nhiều", "Most played"), mostPlayed.size, mostPlayed.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "most-played") } }
                item { AutoPlaylistRow(tr("Mới thêm vào", "Recently added"), recentlyAdded.size, recentlyAdded.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "recently-added") } }
                item { AutoPlaylistRow(tr("Yêu thích", "Favorites"), favorites.count, favorites.artworkId) { navController?.navigate("playlist/auto/" + "favorites") } }
                item { AutoPlaylistRow("Hi-Res", hires.count, hires.artworkId) { navController?.navigate("playlist/auto/" + "hires") } }
                item { AutoPlaylistRow("Lossless", lossless.count, lossless.artworkId) { navController?.navigate("playlist/auto/" + "lossless") } }
                item { AutoPlaylistRow("Lossy", lossy.count, lossy.artworkId) { navController?.navigate("playlist/auto/" + "lossy") } }

                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text(tr("PLAYLIST CỦA TÔI", "MY PLAYLISTS"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(start = 18.dp, top = 24.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                items(playlists, key = { it.id }) { playlist ->
                    val summary = playlistSummaries[playlist.id]
                    AutoPlaylistRow(playlist.name, summary?.trackCount ?: 0, summary?.artworkId) {
                        navController?.navigate("playlist/custom/${playlist.id}")
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Text(tr("TỰ ĐỘNG", "AUTOMATIC"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                item {
                    AutoPlaylistRow(tr("Nghe nhiều", "Most played"), mostPlayed.size, mostPlayed.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "most-played") }
                    AutoPlaylistRow(tr("Mới thêm vào", "Recently added"), recentlyAdded.size, recentlyAdded.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "recently-added") }
                    AutoPlaylistRow(tr("Yêu thích", "Favorites"), favorites.count, favorites.artworkId) { navController?.navigate("playlist/auto/" + "favorites") }
                    AutoPlaylistRow("Hi-Res", hires.count, hires.artworkId) { navController?.navigate("playlist/auto/" + "hires") }
                    AutoPlaylistRow("Lossless", lossless.count, lossless.artworkId) { navController?.navigate("playlist/auto/" + "lossless") }
                    AutoPlaylistRow("Lossy", lossy.count, lossy.artworkId) { navController?.navigate("playlist/auto/" + "lossy") }
                }

                item {
                    Text(tr("PLAYLIST CỦA TÔI", "MY PLAYLISTS"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(start = 18.dp, top = 24.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                items(playlists, key = { it.id }) { playlist ->
                    val summary = playlistSummaries[playlist.id]
                    AutoPlaylistRow(playlist.name, summary?.trackCount ?: 0, summary?.artworkId) {
                        navController?.navigate("playlist/custom/${playlist.id}")
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoPlaylistRow(name: String, count: Int, artworkId: Long?, onClick: () -> Unit) {
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    // Coil decodes at the size of the row and keeps the result; no full-size bitmap per row.
    val artwork by produceState(ArtworkModels.cached(artworkId), artworkId) { value = ArtworkModels.load(database.artworkDao(), artworkId) }

    val rowShape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(rowShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), rowShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (artwork != null) {
            coil3.compose.AsyncImage(
                model = artwork,
                contentDescription = null,
                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .24f), MaterialTheme.colorScheme.tertiary.copy(alpha = .12f)))), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
            }
        }

        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(tr("$count bài hát", if (count == 1) "1 song" else "$count songs"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PlaylistDetailView(
    title: String,
    tracks: List<TrackEntity>,
    onPlay: (Int) -> Unit,
    onRemoveTrack: ((Long) -> Unit)?,
    onMoveTrack: ((Int, Int) -> Unit)?,
    onAddTrack: (() -> Unit)?,
    onPlayNext: (() -> Unit)? = null,
    onRename: (() -> Unit)? = null,
    onDeletePlaylist: (() -> Unit)? = null,
    onRemoveTracks: ((Set<Long>) -> Unit)? = null,
    onExport: (() -> Unit)? = null,
    onShuffle: (() -> Unit)? = null,
    vietnamese: Boolean = true,
) {
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val firstArtworkId = tracks.firstOrNull()?.artworkId
    val artworkBytes by produceState(initialValue = null as ByteArray?, key1 = firstArtworkId) {
        this.value = if (firstArtworkId != null) withContext(Dispatchers.IO) {
            ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(firstArtworkId))
        } else null
    }
    val artwork = produceState<android.graphics.Bitmap?>(initialValue = null, key1 = artworkBytes) {
        this.value = withContext(Dispatchers.Default) { BoundedArtworkDecoder.decode(artworkBytes, 1024) }
    }.value
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    val actions: @Composable (Boolean) -> Unit = { stacked ->
        PlaylistActions(vietnamese, tracks.isNotEmpty(), stacked, { onPlay(0) }, onShuffle, onPlayNext, onAddTrack, onRename, onExport, onDeletePlaylist)
    }
    val selectionBar: @Composable () -> Unit = {
        if (selectedIds.isNotEmpty() && onRemoveTracks != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (vietnamese) "Đã chọn ${selectedIds.size} bài" else "${selectedIds.size} selected", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface)
                TextButton(onClick = { onRemoveTracks(selectedIds); selectedIds = emptySet() }) { Text(if (vietnamese) "Xóa đã chọn" else "Remove selected") }
            }
        }
    }
    val trackControls: @Composable (Int, TrackEntity) -> Unit = { index, track ->
        PlaylistTrackControls(vietnamese, track, index, tracks.lastIndex, track.id in selectedIds,
            { checked -> selectedIds = if (checked) selectedIds + track.id else selectedIds - track.id }, onMoveTrack, onRemoveTrack)
    }

    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.material3.Card(
                Modifier.weight(.28f).fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
            ) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .22f), androidx.compose.ui.graphics.Color.Transparent))).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    // A phone on its side has about 200 dp here: a small cover beside the name keeps every button on screen.
                    Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                            if (artwork != null) androidx.compose.foundation.Image(artwork.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            else Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(tracks.size.toString() + if (vietnamese) " bài hát" else " songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    actions(true)
                }
            }
            Column(Modifier.weight(.72f).fillMaxHeight()) {
            selectionBar()
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPlay(index) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, "0"[0]), Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val codecText = listOfNotNull(track.artistName ?: track.albumArtist, track.codec, track.bitDepth?.let { it.toString() + "bit" }, track.sampleRate?.let { (it/1000f).toString() + "kHz" }).joinToString(" • ")
                            Text(codecText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (onRemoveTrack != null) {
                            trackControls(index, track)
                        } else {
                            Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.26f), androidx.compose.ui.graphics.Color.Transparent)))) {
            Row(Modifier.fillMaxWidth().padding(top = 32.dp, start = 20.dp, end = 20.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (artwork != null) {
                    androidx.compose.foundation.Image(artwork.asImageBitmap(), null, Modifier.size(136.dp).shadow(18.dp, RoundedCornerShape(20.dp), spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .55f)).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.size(136.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column(Modifier.weight(1f)) {
                    Text("PLAYLIST", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = MaterialTheme.colorScheme.primary)
                    Text(title, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(tracks.size.toString() + if (vietnamese) " bài hát" else " songs", Modifier.padding(top = 4.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Box(Modifier.padding(start = 20.dp, end = 12.dp, bottom = 12.dp)) { actions(false) }

        selectionBar()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).clickable { onPlay(index) }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((index + 1).toString().padStart(2, "0"[0]), Modifier.width(36.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val codecText = listOfNotNull(track.artistName ?: track.albumArtist, track.codec, track.bitDepth?.let { it.toString() + "bit" }, track.sampleRate?.let { (it/1000f).toString() + "kHz" }).joinToString(" • ")
                        Text(codecText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                        if (onRemoveTrack != null) {
                            trackControls(index, track)
                    } else {
                        Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Play and shuffle always fit; everything else is in the menu. [stacked] is for the narrow landscape card. */
@Composable
private fun PlaylistActions(
    vi: Boolean, hasTracks: Boolean, stacked: Boolean, onPlayAll: () -> Unit, onShuffle: (() -> Unit)?, onPlayNext: (() -> Unit)?,
    onAddTrack: (() -> Unit)?, onRename: (() -> Unit)?, onExport: (() -> Unit)?, onDelete: (() -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    val play: @Composable (Modifier) -> Unit = { modifier ->
        Button(onClick = onPlayAll, enabled = hasTracks, modifier = modifier.height(48.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Icon(Icons.Outlined.PlayArrow, null)
            Text(if (vi) "Phát tất cả" else "Play all", Modifier.padding(start = 8.dp), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
    val more: @Composable () -> Unit = {
        if (onShuffle != null) FilledTonalIconButton(onClick = onShuffle, enabled = hasTracks, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Outlined.Shuffle, if (vi) "Trộn bài" else "Shuffle")
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, if (vi) "Tùy chọn playlist" else "Playlist options", tint = MaterialTheme.colorScheme.onSurface) }
            DropdownMenu(menu, { menu = false }) {
                @Composable fun entry(label: String, enabled: Boolean = true, action: (() -> Unit)?) {
                    if (action != null) DropdownMenuItem({ Text(label) }, { menu = false; action() }, enabled = enabled)
                }
                entry(if (vi) "Thêm bài hát" else "Add songs", action = onAddTrack)
                entry(if (vi) "Phát tiếp theo" else "Play next", hasTracks, onPlayNext)
                entry(if (vi) "Đổi tên" else "Rename", action = onRename)
                entry(if (vi) "Xuất file M3U8" else "Export M3U8 file", hasTracks, onExport)
                entry(if (vi) "Xóa playlist" else "Delete playlist", action = onDelete)
            }
        }
    }
    if (stacked) Column(horizontalAlignment = Alignment.CenterHorizontally) {
        play(Modifier.fillMaxWidth())
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { more() }
    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        play(Modifier.weight(1f))
        more()
    }
}

/** One checkbox and one menu per song: four buttons in a row left no room for the title on a phone. */
@Composable
private fun PlaylistTrackControls(
    vi: Boolean, track: TrackEntity, index: Int, lastIndex: Int, selected: Boolean, onSelected: (Boolean) -> Unit,
    onMove: ((Int, Int) -> Unit)?, onRemove: ((Long) -> Unit)?,
) {
    var menu by remember { mutableStateOf(false) }
    Checkbox(checked = selected, onCheckedChange = onSelected)
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, if (vi) "Tùy chọn ${track.title}" else "Options for ${track.title}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(menu, { menu = false }) {
            if (onMove != null) {
                DropdownMenuItem({ Text(if (vi) "Chuyển lên" else "Move up") }, { menu = false; onMove(index, index - 1) }, enabled = index > 0)
                DropdownMenuItem({ Text(if (vi) "Chuyển xuống" else "Move down") }, { menu = false; onMove(index, index + 1) }, enabled = index < lastIndex)
            }
            if (onRemove != null) DropdownMenuItem({ Text(if (vi) "Xóa khỏi playlist" else "Remove from playlist") }, { menu = false; onRemove(track.id) })
        }
    }
}

@Composable
fun PlaylistDetailScreenRoute(type: String, id: String, playbackController: PlaybackController, vietnamese: Boolean, onDeleted: () -> Unit = {}) {
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val trackDao = database.trackDao()

    val tracksFlow = remember(type, id) {
        when (type) {
            "auto" -> when (id) {
                "most-played" -> trackDao.observeMostPlayed()
                "recently-added" -> trackDao.observeRecentlyAdded()
                "favorites" -> trackDao.observeFavorites()
                "hires" -> trackDao.observeByQuality("Hires")
                "lossless" -> trackDao.observeByQuality("Lossless")
                "lossy" -> trackDao.observeByQuality("Lossy")
                else -> kotlinx.coroutines.flow.flowOf(emptyList())
            }
            "custom" -> id.toLongOrNull()?.let { database.playlistDao().observeTracks(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
            else -> kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }

    val tracks by tracksFlow.collectAsStateWithLifecycle(emptyList())

    val titleFlow = remember(type, id, vietnamese) {
        when (type) {
            "auto" -> kotlinx.coroutines.flow.flowOf(when (id) {
                "most-played" -> if (vietnamese) "Nghe nhiều" else "Most played"
                "recently-added" -> if (vietnamese) "Mới thêm vào" else "Recently added"
                "favorites" -> if (vietnamese) "Yêu thích" else "Favorites"
                "hires" -> "Hi-Res"
                "lossless" -> "Lossless"
                "lossy" -> "Lossy"
                else -> "Playlist"
            })
            "custom" -> id.toLongOrNull()?.let { database.playlistDao().observeAll().map { list -> list.find { p -> p.id == it }?.name ?: "Playlist" } } ?: kotlinx.coroutines.flow.flowOf("Playlist")
            else -> kotlinx.coroutines.flow.flowOf("Playlist")
        }
    }

    val title by titleFlow.collectAsStateWithLifecycle("Playlist")

    val scope = rememberCoroutineScope()

    var showAddDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(title) { mutableStateOf(title) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) {
            val exported = tracks
            val playlistName = title
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    runCatching {
                        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(M3u8.write(exported, playlistName).toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                android.widget.Toast.makeText(context, if (saved) (if (vietnamese) "Đã xuất ${exported.size} bài ra file M3U8." else "Exported ${exported.size} songs to M3U8.")
                    else (if (vietnamese) "Không thể ghi file M3U8." else "Could not write the M3U8 file."), android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    if (showAddDialog && type == "custom") {
        // Never load the whole library into the dialog: search and show the first 100 matches.
        var addQuery by remember { mutableStateOf("") }
        var allTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }
        LaunchedEffect(addQuery) {
            if (addQuery.isNotEmpty()) kotlinx.coroutines.delay(200)
            allTracks = withContext(Dispatchers.IO) { database.libraryDao().searchLibraryPage(addQuery.trim(), 100, 0) }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(tr("Thêm bài hát", "Add songs")) },
            text = {
                Column {
                OutlinedTextField(addQuery, { addQuery = it }, singleLine = true, label = { Text(tr("Tìm bài hát", "Search songs")) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(allTracks, key = { it.id }) { track ->
                        Row(Modifier.fillMaxWidth().clickable {
                            scope.launch { id.toLongOrNull()?.let { pid -> database.playlistDao().appendTrack(pid, track.id) } }
                            showAddDialog = false
                        }.padding(vertical = 12.dp)) {
                            Text(track.title, maxLines = 1)
                        }
                    }
                }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text(tr("Đóng", "Close")) }
            }
        )
    }
    if (showRenameDialog && type == "custom") {
        AlertDialog(onDismissRequest = { showRenameDialog = false }, title = { Text(tr("Đổi tên playlist", "Rename playlist")) },
            text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true, label = { Text(tr("Tên playlist", "Playlist name")) }) },
            confirmButton = { TextButton(onClick = { scope.launch { id.toLongOrNull()?.let { database.playlistDao().rename(it, renameText.trim()) } }; showRenameDialog = false }) { Text(tr("Lưu", "Save")) } },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text(tr("Hủy", "Cancel")) } })
    }
    if (showDeleteDialog && type == "custom") {
        AlertDialog(onDismissRequest = { showDeleteDialog = false }, title = { Text(tr("Xóa playlist?", "Delete playlist?")) }, text = { Text(tr("Playlist và danh sách bài hát sẽ bị xóa. File nhạc được giữ nguyên.", "The playlist and its song list will be deleted. The music files stay.")) },
            confirmButton = { TextButton(onClick = { showDeleteDialog = false; scope.launch { id.toLongOrNull()?.let { database.playlistDao().delete(it) }; withContext(Dispatchers.Main) { onDeleted() } } }) { Text(tr("Xóa", "Delete")) } },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text(tr("Hủy", "Cancel")) } })
    }

    PlaylistDetailView(
        title = title,
        tracks = tracks,
        onPlay = { index ->
            val requestedTracks = tracks
            playbackController.playPreparedQueue {
                withContext(Dispatchers.Default) {
                    val queue = buildPlaybackQueue(context, requestedTracks.map { it.asDomain() }, index)
                    queue.items to queue.startIndex
                }
            }
        },
        onShuffle = {
            val requestedTracks = tracks.shuffled()
            playbackController.playPreparedQueue(shuffle = true) {
                withContext(Dispatchers.Default) {
                    val queue = buildPlaybackQueue(context, requestedTracks.map { it.asDomain() }, 0)
                    queue.items to queue.startIndex
                }
            }
        },
        vietnamese = vietnamese,
        onPlayNext = if (type == "custom") { {
            scope.launch {
                val queue = withContext(Dispatchers.Default) { buildPlaybackQueue(context, tracks.map { it.asDomain() }, 0) }
                playbackController.playNext(queue.items)
            }
        } } else null,
        onRemoveTrack = if (type == "custom") { trackId ->
            scope.launch { id.toLongOrNull()?.let { pid -> database.playlistDao().removeTrack(pid, trackId) } }
        } else null,
        onMoveTrack = if (type == "custom") { from, to ->
            scope.launch { id.toLongOrNull()?.let { pid -> database.playlistDao().moveTrack(pid, from, to) } }
        } else null,
        onAddTrack = if (type == "custom") { { showAddDialog = true } } else null,
        onRename = if (type == "custom") { { renameText = title; showRenameDialog = true } } else null,
        onDeletePlaylist = if (type == "custom") { { showDeleteDialog = true } } else null,
        onExport = { exportLauncher.launch(title.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "playlist" } + ".m3u8") },
        onRemoveTracks = if (type == "custom") { selected -> scope.launch { id.toLongOrNull()?.let { pid -> database.playlistDao().removeTracks(pid, selected) } } } else null,
    )
}

private const val M3U_MAX_BYTES = 8 * 1024 * 1024

/** Reads an M3U8 file, matches it against the library and creates a playlist; returns the message to show. */
private suspend fun importM3u8(context: android.content.Context, uri: android.net.Uri, vi: Boolean): String = withContext(Dispatchers.IO) {
    try {
        val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                out.write(buffer, 0, read)
                require(out.size() <= M3U_MAX_BYTES) { "too large" }
            }
            out.toByteArray()
        }
        val playlist = M3u8.parse(String(bytes, Charsets.UTF_8))
        if (playlist.entries.isEmpty()) return@withContext if (vi) "File không có bài hát nào." else "The file has no songs."
        val dao = MusicDatabaseProvider.get(context).playlistDao()
        val match = M3u8.match(playlist.entries, dao.libraryTrackRefs())
        if (match.trackIds.isEmpty()) return@withContext if (vi) "Không bài nào trong file khớp với thư viện. Hãy quét thư viện trước." else "None of the songs in the file match your library. Scan the library first."
        val fileName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
        val name = playlist.name ?: fileName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Imported playlist"
        dao.createWithTracks(name, match.trackIds)
        val missing = match.unmatched.size
        if (vi) "Đã nhập “$name”: ${match.trackIds.size} bài" + if (missing > 0) ", $missing bài không khớp." else "."
        else "Imported “$name”: ${match.trackIds.size} songs" + if (missing > 0) ", $missing not found." else "."
    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
    catch (_: Exception) { if (vi) "Không thể đọc file M3U8 (quá lớn hoặc không đọc được)." else "Could not read the M3U8 file (too large or unreadable)." }
}
