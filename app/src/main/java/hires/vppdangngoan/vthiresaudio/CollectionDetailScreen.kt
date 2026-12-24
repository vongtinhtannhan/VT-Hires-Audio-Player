package hires.vppdangngoan.vthiresaudio

import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkModels
import hires.vppdangngoan.vthiresaudio.core.database.LibraryFolderRef
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.RecentAlbum
import hires.vppdangngoan.vthiresaudio.core.model.Track
import hires.vppdangngoan.vthiresaudio.feature.library.SelectionBar
import hires.vppdangngoan.vthiresaudio.feature.library.SongActions
import hires.vppdangngoan.vthiresaudio.feature.library.SongMenuButton
import hires.vppdangngoan.vthiresaudio.feature.library.buildPlaybackQueue
import hires.vppdangngoan.vthiresaudio.feature.library.discStarts
import hires.vppdangngoan.vthiresaudio.feature.library.rememberSongActions
import hires.vppdangngoan.vthiresaudio.feature.library.toggled
import hires.vppdangngoan.vthiresaudio.feature.library.totalDuration
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The songs of one album, artist, genre, year or folder. */
@Composable
fun CollectionDetailScreen(
    kind: String,
    value: String,
    controller: PlaybackController,
    vietnamese: Boolean = false,
    onOpenAlbum: (Long) -> Unit = {},
    viewModel: MainViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    LaunchedEffect(kind, value) { viewModel.setCollectionQuery(kind, value) }
    val tracks by viewModel.collectionTracks.collectAsStateWithLifecycle()
    val folderName = if (kind == "folder") LibraryFolderRef.parse(value)?.path?.trimEnd('/')?.substringAfterLast('/')?.ifBlank { "/" } else null
    val title by produceState(folderName ?: if (kind == "album_id") "" else value, kind, value) {
        if (kind == "album_id") this.value = value.toLongOrNull()?.let { MusicDatabaseProvider.get(context).trackDao().findAlbumById(it)?.title }.orEmpty()
    }
    val artworkId = tracks.firstOrNull { it.artworkId != null }?.artworkId
    val artwork by produceState<Bitmap?>(null, artworkId) {
        val bytes = viewModel.loadArtworkBytes(artworkId)
        this.value = withContext(Dispatchers.Default) { BoundedArtworkDecoder.decode(bytes, 1024) }
    }
    val isAlbum = kind == "album" || kind == "album_id"
    val discs = remember(tracks) { if (isAlbum) discStarts(tracks) else emptyMap() }
    val albumIds = remember(tracks) { if (kind == "artist") tracks.mapNotNull { it.albumId }.distinct() else emptyList() }
    val albums by produceState(emptyList<RecentAlbum>(), albumIds) {
        val dao = MusicDatabaseProvider.get(context).libraryDao()
        this.value = albumIds.chunked(500).flatMap { dao.recentAlbumsById(it) }.sortedBy { it.title.lowercase() }
    }
    val ids = remember(tracks) { tracks.map { it.id } }

    var chosen by remember(kind, value) { mutableStateOf(emptyList<Long>()) }
    val selection = remember(chosen, ids) { ids.toHashSet().let { visible -> chosen.filter { it in visible } } }
    val actions = rememberSongActions(controller, vietnamese) { chosen = emptyList() }
    BackHandler(selection.isNotEmpty()) { chosen = emptyList() }

    fun play(songs: List<Track>, index: Int) {
        if (songs.isEmpty()) return
        controller.playPreparedQueue {
            withContext(Dispatchers.Default) { buildPlaybackQueue(context, songs, index).let { it.items to it.startIndex } }
        }
    }
    // The queue itself is in the wanted order; a shuffle mode left on would change it again.
    val playAll = { controller.setShuffleEnabled(false); play(tracks, 0) }
    val shuffle = { controller.setShuffleEnabled(false); play(tracks.shuffled(), 0) }
    // Favourites made by this button, so a second tap takes back only those.
    var liked by remember(kind, value) { mutableStateOf(emptyList<Long>()) }
    val allFavorite = tracks.isNotEmpty() && tracks.all { it.isFavorite }
    val favorite = {
        if (allFavorite) { actions.setFavorite(liked.ifEmpty { ids }, false); liked = emptyList() }
        else { liked = tracks.filterNot { it.isFavorite }.map { it.id }; actions.setFavorite(liked, true) }
    }
    val summary = if (tracks.isEmpty()) "" else listOfNotNull(if (vietnamese) "${tracks.size} bài hát" else if (tracks.size == 1) "1 song" else "${tracks.size} songs", totalDuration(tracks, vietnamese)).joinToString(" · ")

    val buttons: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val padding = PaddingValues(horizontal = 10.dp)
            Button({ playAll() }, Modifier.weight(1f).height(46.dp), enabled = tracks.isNotEmpty(), shape = CircleShape, contentPadding = padding) {
                Icon(Icons.Outlined.PlayArrow, null, Modifier.size(20.dp)); Text(if (vietnamese) "Phát tất cả" else "Play all", Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton({ shuffle() }, Modifier.weight(1f).height(46.dp), enabled = tracks.isNotEmpty(), shape = CircleShape, contentPadding = padding) {
                Icon(Icons.Outlined.Shuffle, null, Modifier.size(20.dp)); Text(if (vietnamese) "Trộn bài" else "Shuffle", Modifier.padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row {
            val tint = MaterialTheme.colorScheme.onSurfaceVariant
            IconButton({ actions.addToQueue(ids) }, enabled = tracks.isNotEmpty()) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, if (vietnamese) "Thêm tất cả vào hàng đợi" else "Add all to queue", tint = tint) }
            IconButton({ actions.addToPlaylist(ids) }, enabled = tracks.isNotEmpty()) { Icon(Icons.AutoMirrored.Outlined.PlaylistAdd, if (vietnamese) "Thêm tất cả vào playlist" else "Add all to a playlist", tint = tint) }
            IconButton({ favorite() }, enabled = tracks.isNotEmpty()) {
                Icon(if (allFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, if (allFavorite) (if (vietnamese) "Bỏ yêu thích tất cả" else "Remove all from favorites") else (if (vietnamese) "Yêu thích tất cả" else "Add all to favorites"), tint = if (allFavorite) Color(0xFFFF6B9A) else tint)
            }
        }
    }
    val songs: @Composable (Modifier, (@Composable () -> Unit)?) -> Unit = { modifier, header ->
        LazyColumn(modifier, contentPadding = PaddingValues(bottom = 20.dp)) {
            if (header != null) item(key = "header", contentType = "header") { header() }
            if (albums.isNotEmpty()) item(key = "albums", contentType = "albums") { ArtistAlbums(albums, vietnamese, onOpenAlbum) }
            itemsIndexed(tracks, key = { _, track -> track.id }, contentType = { _, _ -> "song" }) { index, track ->
                Column {
                    discs[index]?.let { disc -> SectionLabel(if (vietnamese) "ĐĨA $disc" else "DISC $disc") }
                    val number = if (isAlbum) track.trackNumber ?: (index + 1) else index + 1
                    CollectionSongRow(track, number, selection.isNotEmpty(), track.id in selection, actions, vietnamese,
                        onClick = { if (selection.isEmpty()) play(tracks, index) else chosen = selection.toggled(track.id) }, onLongClick = { chosen = selection.toggled(track.id) })
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (selection.isNotEmpty()) SelectionBar(selection, actions, canDownload = tracks.any { it.uri.startsWith("navidrome://") }, vi = vietnamese, onSelectAll = { chosen = ids }, onClear = { chosen = emptyList() })
        if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            Row(Modifier.weight(1f).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Card(Modifier.weight(.34f).fillMaxHeight(), shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .22f), Color.Transparent))).verticalScroll(rememberScrollState()).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                        // A phone on its side has no room for a large cover above the buttons.
                        if (LocalConfiguration.current.screenHeightDp < 480) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            CollectionCover(artwork, 60.dp)
                            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            CollectionCover(artwork, 160.dp)
                            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
                        }
                        buttons()
                    }
                }
                songs(Modifier.weight(.66f).fillMaxHeight(), null)
            }
        } else songs(Modifier.weight(1f)) {
            // Scrolls away with the songs, so a long list gets the whole screen.
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.26f), Color.Transparent))).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CollectionCover(artwork, 120.dp)
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(kindLabel(kind, vietnamese), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = MaterialTheme.colorScheme.primary)
                        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        Text(summary, Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                buttons()
            }
        }
    }
}

private fun kindLabel(kind: String, vi: Boolean) = when (kind.removeSuffix("_unknown").removeSuffix("_id")) {
    "album" -> "ALBUM"
    "artist" -> if (vi) "NGHỆ SĨ" else "ARTIST"
    "genre" -> if (vi) "THỂ LOẠI" else "GENRE"
    "folder" -> if (vi) "THƯ MỤC" else "FOLDER"
    "year" -> if (vi) "NĂM" else "YEAR"
    else -> kind.uppercase()
}

@Composable
private fun SectionLabel(text: String) = Text(text, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.5.sp), color = MaterialTheme.colorScheme.primary)

@Composable
private fun CollectionCover(artwork: Bitmap?, size: Dp) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(size).shadow(16.dp, shape, spotColor = Color.Black.copy(alpha = .5f)).clip(shape).background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer))), contentAlignment = Alignment.Center) {
        if (artwork != null) Image(remember(artwork) { artwork.asImageBitmap() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(size * .45f), tint = scheme.primary)
    }
}

@Composable
private fun ArtistAlbums(albums: List<RecentAlbum>, vi: Boolean, onOpen: (Long) -> Unit) {
    val dao = MusicDatabaseProvider.get(LocalContext.current).artworkDao()
    Column {
        SectionLabel(if (vi) "ALBUM · ${albums.size}" else "ALBUMS · ${albums.size}")
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(albums, key = { it.id }) { album ->
                val shape = RoundedCornerShape(16.dp)
                Column(Modifier.width(116.dp).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).clickable { onOpen(album.id) }) {
                    val cover by produceState(ArtworkModels.cached(album.artworkId), album.artworkId) { value = ArtworkModels.load(dao, album.artworkId) }
                    Box(Modifier.size(116.dp).clip(shape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                        if (cover != null) AsyncImage(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Outlined.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(album.title, Modifier.padding(top = 6.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        SectionLabel(if (vi) "BÀI HÁT" else "SONGS")
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CollectionSongRow(track: Track, number: Int, selecting: Boolean, isSelected: Boolean, actions: SongActions, vi: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) scheme.primary.copy(alpha = .18f) else Color.Transparent)
            .combinedClickable(onLongClickLabel = if (vi) "Chọn bài hát" else "Select song", onLongClick = onLongClick, onClick = onClick)
            .semantics { if (selecting) selected = isSelected }
            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(number.toString(), Modifier.width(32.dp), style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val details = listOfNotNull(track.artistName ?: track.albumArtist, track.codec?.uppercase(), track.bitDepth?.let { "$it bit" }, track.sampleRate?.let { "${(it / 1000f).toString().removeSuffix(".0")} kHz" })
            Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        if (selecting) Spacer(Modifier.size(width = 14.dp, height = 48.dp)) else SongMenuButton(track.id, track.title, track.uri, track.isFavorite, actions, vi)
    }
}
