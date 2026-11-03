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
import androidx.compose.material.icons.outlined.DeleteOutline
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
import hires.vppdangngoan.vthiresaudio.core.database.PlaylistEntity
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import hires.vppdangngoan.vthiresaudio.core.database.asDomain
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
    var selectedPlaylistId by remember { mutableStateOf<Long?>(null) }
    var automaticPlaylist by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val allTracks by dao.observeAllTracks().collectAsStateWithLifecycle(emptyList())
    val selectedTracks by remember(selectedPlaylistId) {
        selectedPlaylistId?.let { dao.observeTracks(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())

    val mostPlayed by trackDao.observeMostPlayed().collectAsStateWithLifecycle(emptyList())
    val recentlyAdded by trackDao.observeRecentlyAdded().collectAsStateWithLifecycle(emptyList())
    val favorites by trackDao.observeFavorites().collectAsStateWithLifecycle(emptyList())
    val hires by trackDao.observeByQuality("Hires").collectAsStateWithLifecycle(emptyList())
    val lossless by trackDao.observeByQuality("Lossless").collectAsStateWithLifecycle(emptyList())
    val lossy by trackDao.observeByQuality("Lossy").collectAsStateWithLifecycle(emptyList())



    // List View
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Tên playlist mới") },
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
                Icon(Icons.Default.Add, contentDescription = "Thêm")
            }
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
                    Text("TỰ ĐỘNG", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                item { AutoPlaylistRow("Nghe nhiều", mostPlayed.size, mostPlayed.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "most-played") } }
                item { AutoPlaylistRow("Mới thêm vào", recentlyAdded.size, recentlyAdded.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "recently-added") } }
                item { AutoPlaylistRow("Yêu thích", favorites.size, favorites.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "favorites") } }
                item { AutoPlaylistRow("Hi-Res", hires.size, hires.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "hires") } }
                item { AutoPlaylistRow("Lossless", lossless.size, lossless.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "lossless") } }
                item { AutoPlaylistRow("Lossy", lossy.size, lossy.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "lossy") } }

                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Text("PLAYLIST CỦA TÔI", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(start = 18.dp, top = 24.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                items(playlists, key = { it.id }) { playlist ->
                    val playlistTracks by dao.observeTracks(playlist.id).collectAsStateWithLifecycle(emptyList())
                    AutoPlaylistRow(playlist.name, playlistTracks.size, playlistTracks.firstOrNull()?.artworkId) {
                        selectedPlaylistId = playlist.id
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
                item {
                    Text("TỰ ĐỘNG", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                item {
                    AutoPlaylistRow("Nghe nhiều", mostPlayed.size, mostPlayed.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "most-played") }
                    AutoPlaylistRow("Mới thêm vào", recentlyAdded.size, recentlyAdded.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "recently-added") }
                    AutoPlaylistRow("Yêu thích", favorites.size, favorites.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "favorites") }
                    AutoPlaylistRow("Hi-Res", hires.size, hires.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "hires") }
                    AutoPlaylistRow("Lossless", lossless.size, lossless.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "lossless") }
                    AutoPlaylistRow("Lossy", lossy.size, lossy.firstOrNull()?.artworkId) { navController?.navigate("playlist/auto/" + "lossy") }
                }

                item {
                    Text("PLAYLIST CỦA TÔI", style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), modifier = Modifier.padding(start = 18.dp, top = 24.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.primary)
                }
                items(playlists, key = { it.id }) { playlist ->
                    val playlistTracks by dao.observeTracks(playlist.id).collectAsStateWithLifecycle(emptyList())
                    AutoPlaylistRow(playlist.name, playlistTracks.size, playlistTracks.firstOrNull()?.artworkId) {
                        selectedPlaylistId = playlist.id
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
    val artworkBytes by produceState(initialValue = null as ByteArray?, key1 = artworkId) {
        this.value = if (artworkId != null) withContext(Dispatchers.IO) {
            ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(artworkId))
        } else null
    }
    val artwork = produceState<android.graphics.Bitmap?>(initialValue = null, key1 = artworkBytes) {
        this.value = withContext(Dispatchers.Default) { BoundedArtworkDecoder.decode(artworkBytes, 1024) }
    }.value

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
            androidx.compose.foundation.Image(
                bitmap = artwork.asImageBitmap(),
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
            Text("${count} bài hát", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    val vietnamese = remember { context.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("vietnamese", false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            androidx.compose.material3.Card(
                Modifier.weight(.28f).fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
            ) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .22f), androidx.compose.ui.graphics.Color.Transparent))).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(130.dp).shadow(16.dp, RoundedCornerShape(20.dp), spotColor = androidx.compose.ui.graphics.Color.Black.copy(alpha = .5f)).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = .18f)), contentAlignment = Alignment.Center) {
                        if (artwork != null) androidx.compose.foundation.Image(artwork.asImageBitmap(), "Album artwork", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(tracks.size.toString() + if (vietnamese) " bài hát" else " tracks", Modifier.padding(top = 4.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .72f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlay(0) }, enabled = tracks.isNotEmpty(), modifier = Modifier.weight(1f).height(44.dp), shape = CircleShape, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Outlined.PlayArrow, null); Text(if (vietnamese) "Phát tất cả" else "Play all", Modifier.padding(start = 8.dp)) }
                        if (onPlayNext != null) OutlinedButton(onClick = onPlayNext, enabled = tracks.isNotEmpty(), modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (vietnamese) "Tiếp theo" else "Play next") }
                        if (onAddTrack != null) {
                            OutlinedButton(onClick = onAddTrack, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 12.dp)) { Icon(Icons.Default.Add, null) }
                        }
                        if (onRename != null) OutlinedButton(onClick = onRename, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Đổi tên") }
                        if (onDeletePlaylist != null) OutlinedButton(onClick = onDeletePlaylist, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Xóa") }
                    }
                }
            }
            LazyColumn(Modifier.weight(.72f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 12.dp)) {
                itemsIndexed(tracks, key = { _, t -> t.id }) { index, track ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPlay(index) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, "0"[0]), Modifier.width(32.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val codecText = listOfNotNull(track.artistName ?: track.albumArtist, track.codec, track.bitDepth?.let { it.toString() + "bit" }, track.sampleRate?.let { (it/1000f).toString() + "kHz" }).joinToString(" • ")
                            Text(codecText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (onRemoveTrack != null) {
                            Checkbox(checked = track.id in selectedIds, onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + track.id else selectedIds - track.id })
                            IconButton(onClick = { if (index > 0) onMoveTrack?.invoke(index, index - 1) }, enabled = index > 0) { Text("↑") }
                            IconButton(onClick = { if (index < tracks.lastIndex) onMoveTrack?.invoke(index, index + 1) }, enabled = index < tracks.lastIndex) { Text("↓") }
                            IconButton(onClick = { onRemoveTrack(track.id) }) { Icon(Icons.Outlined.DeleteOutline, "Xóa", tint = MaterialTheme.colorScheme.error) }
                        } else {
                            Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.26f), androidx.compose.ui.graphics.Color.Transparent)))) {
            Row(Modifier.fillMaxWidth().padding(top = 32.dp, start = 20.dp, end = 20.dp, bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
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
                    Text(tracks.size.toString() + if (vietnamese) " bài hát" else " tracks", Modifier.padding(top = 4.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlay(0) }, enabled = tracks.isNotEmpty(), modifier = Modifier.weight(1f).height(44.dp), shape = CircleShape, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Outlined.PlayArrow, null); Text(if (vietnamese) "Phát tất cả" else "Play all", Modifier.padding(start = 8.dp), maxLines = 1) }
                        if (onPlayNext != null) OutlinedButton(onClick = onPlayNext, enabled = tracks.isNotEmpty(), modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (vietnamese) "Tiếp theo" else "Play next") }
                        if (onAddTrack != null) {
                            OutlinedButton(onClick = onAddTrack, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 12.dp)) { Icon(Icons.Default.Add, null) }
                        }
                        if (onRename != null) OutlinedButton(onClick = onRename, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Đổi tên") }
                        if (onDeletePlaylist != null) OutlinedButton(onClick = onDeletePlaylist, modifier = Modifier.height(44.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("Xóa") }
                    }
                }
            }
        }

        if (selectedIds.isNotEmpty() && onRemoveTracks != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Đã chọn ${selectedIds.size} bài", Modifier.weight(1f))
                TextButton(onClick = { onRemoveTracks(selectedIds); selectedIds = emptySet() }) { Text("Xóa đã chọn") }
            }
        }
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
                            Checkbox(checked = track.id in selectedIds, onCheckedChange = { checked -> selectedIds = if (checked) selectedIds + track.id else selectedIds - track.id })
                        IconButton(onClick = { if (index > 0) onMoveTrack?.invoke(index, index - 1) }, enabled = index > 0) { Text("↑") }
                        IconButton(onClick = { if (index < tracks.lastIndex) onMoveTrack?.invoke(index, index + 1) }, enabled = index < tracks.lastIndex) { Text("↓") }
                        IconButton(onClick = { onRemoveTrack(track.id) }) { Icon(Icons.Outlined.DeleteOutline, "Xóa", tint = MaterialTheme.colorScheme.error) }
                    } else {
                        Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun PlaylistDetailScreenRoute(type: String, id: String, playbackController: PlaybackController, vietnamese: Boolean) {
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val trackDao = database.trackDao()

    val tracksFlow = remember(type, id) {
        when (type) {
            "auto" -> when (id) {
                "most-played" -> trackDao.observeMostPlayed()
                "recently-added" -> trackDao.observeRecentlyAdded()
                "favorites" -> trackDao.observeFavorites()
                "hires" -> trackDao.observeByQuality("Hi-Res")
                "lossless" -> trackDao.observeByQuality("Lossless")
                "lossy" -> trackDao.observeByQuality("Lossy")
                else -> kotlinx.coroutines.flow.flowOf(emptyList())
            }
            "custom" -> id.toLongOrNull()?.let { database.playlistDao().observeTracks(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
            else -> kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }

    val tracks by tracksFlow.collectAsStateWithLifecycle(emptyList())

    val titleFlow = remember(type, id) {
        when (type) {
            "auto" -> kotlinx.coroutines.flow.flowOf(when (id) {
                "most-played" -> "Nghe nhiều"
                "recently-added" -> "Mới thêm vào"
                "favorites" -> "Yêu thích"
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
    if (showAddDialog && type == "custom") {
        val allTracks by trackDao.observeAll().collectAsStateWithLifecycle(emptyList())
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Thêm bài hát") },
            text = {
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
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("Đóng") }
            }
        )
    }
    if (showRenameDialog && type == "custom") {
        AlertDialog(onDismissRequest = { showRenameDialog = false }, title = { Text("Đổi tên playlist") },
            text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true, label = { Text("Tên playlist") }) },
            confirmButton = { TextButton(onClick = { scope.launch { id.toLongOrNull()?.let { database.playlistDao().rename(it, renameText.trim()) } }; showRenameDialog = false }) { Text("Lưu") } },
            dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Hủy") } })
    }
    if (showDeleteDialog && type == "custom") {
        AlertDialog(onDismissRequest = { showDeleteDialog = false }, title = { Text("Xóa playlist?") }, text = { Text("Playlist và danh sách bài hát sẽ bị xóa.") },
            confirmButton = { TextButton(onClick = { scope.launch { id.toLongOrNull()?.let { database.playlistDao().delete(it) } }; showDeleteDialog = false }) { Text("Xóa") } },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text("Hủy") } })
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
        onPlayNext = if (type == "custom") { {
            scope.launch {
                val queue = withContext(Dispatchers.Default) { buildPlaybackQueue(context, tracks.map { it.asDomain() }, 0) }
                queue.items.asReversed().forEach { playbackController.playNext(it) }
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
        onRemoveTracks = if (type == "custom") { selected -> scope.launch { id.toLongOrNull()?.let { pid -> selected.forEach { database.playlistDao().removeTrack(pid, it) } } } } else null,
    )
}
