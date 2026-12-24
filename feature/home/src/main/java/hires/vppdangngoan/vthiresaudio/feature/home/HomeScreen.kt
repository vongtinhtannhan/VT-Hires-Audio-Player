package hires.vppdangngoan.vthiresaudio.feature.home

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import hires.vppdangngoan.vthiresaudio.feature.player.tr
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import androidx.media3.common.MediaItem
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.RecentAlbum
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController

@Composable
fun HomeScreen(
    vietnamese: Boolean,
    playbackController: PlaybackController,
    onNavigateToNowPlaying: () -> Unit
) {
    val viewModel: HomeViewModel = viewModel()
    val mostPlayed by viewModel.mostPlayed.collectAsStateWithLifecycle()
    val recentlyAdded by viewModel.recentlyAdded.collectAsStateWithLifecycle()
    val recentlyPlayed by viewModel.recentlyPlayed.collectAsStateWithLifecycle()
    val unplayed by viewModel.unplayed.collectAsStateWithLifecycle()
    val recentlyAddedAlbums by viewModel.recentlyAddedAlbums.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val stats by viewModel.categoryStats.collectAsStateWithLifecycle()

    val config = LocalConfiguration.current
    val isLandscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scrollState = rememberScrollState()

    val onPlayTrack: (TrackEntity) -> Unit = { track ->
        playbackController.playLibraryQueue("all", track.uri)
    }
    val onPlayTracks: (List<TrackEntity>, Boolean) -> Unit = { tracks, shuffle ->
        playbackController.playPreparedQueue(shuffle = shuffle) {
            val items = withContext(Dispatchers.Default) {
                tracks.map { track ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    MediaItem.Builder()
                        .setMediaId(track.uri)
                        .setUri(track.uri)
                        .setMediaMetadata(
                            androidx.media3.common.MediaMetadata.Builder()
                                .setTitle(track.title)
                                .setArtist(track.artistName ?: track.albumArtist)
                                .build(),
                        )
                        .build()
                }
            }
            items to 0
        }
    }
    val onPlayAlbum: (RecentAlbum) -> Unit = { album ->
        playbackController.playPreparedQueue {
            val tracks = viewModel.tracksForAlbum(album.id)
            val items = withContext(Dispatchers.Default) {
                tracks.map { track ->
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    MediaItem.Builder()
                        .setMediaId(track.uri)
                        .setUri(track.uri)
                        .setMediaMetadata(
                            androidx.media3.common.MediaMetadata.Builder()
                                .setTitle(track.title)
                                .setArtist(track.artistName ?: track.albumArtist)
                                .build(),
                        )
                        .build()
                }
            }
            items to 0
        }
    }

    // Transparent so the app-level ambient glow shows through behind the content.
    Surface(modifier = Modifier.fillMaxSize(), color = Color.Transparent) {
        if (isLandscape) {
            Row(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Column(Modifier.weight(1f).verticalScroll(scrollState).padding(end = 10.dp)) {
                    WelcomeSection(vietnamese)
                    Spacer(Modifier.height(18.dp))
                    ResumeCard(vietnamese, viewModel, playbackController, onNavigateToNowPlaying)
                    Spacer(Modifier.height(16.dp))
                    QuickPlaySection(vietnamese, recentlyAdded, mostPlayed, onPlayTracks)
                    Spacer(Modifier.height(24.dp))
                    StatsSection(vietnamese, stats, onRefresh = { viewModel.refreshStats() })
                }
                LazyColumn(Modifier.weight(1f).padding(start = 10.dp)) {
                    ListsSection(vietnamese, mostPlayed, recentlyAdded, recentlyPlayed, unplayed, recentlyAddedAlbums, favorites, viewModel, onPlayTrack, onPlayAlbum)
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
                item(key = "welcome") {
                    Column {
                        WelcomeSection(vietnamese)
                        Spacer(Modifier.height(20.dp))
                        ResumeCard(vietnamese, viewModel, playbackController, onNavigateToNowPlaying)
                        Spacer(Modifier.height(16.dp))
                        QuickPlaySection(vietnamese, recentlyAdded, mostPlayed, onPlayTracks)
                        Spacer(Modifier.height(28.dp))
                    }
                }
                ListsSection(vietnamese, mostPlayed, recentlyAdded, recentlyPlayed, unplayed, recentlyAddedAlbums, favorites, viewModel, onPlayTrack, onPlayAlbum)
                item(key = "stats") {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        StatsSection(vietnamese, stats, onRefresh = { viewModel.refreshStats() })
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

private val HiResGold = Color(0xFFF5C451)
private val LosslessTeal = Color(0xFF4FD1A5)

@Composable
private fun WelcomeSection(vi: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text = "HI-RES AUDIO",
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
        color = scheme.primary,
    )
    Spacer(Modifier.height(2.dp))
    Text(
        text = "VT Hires Audio Player",
        style = MaterialTheme.typography.headlineLarge.copy(brush = Brush.linearGradient(listOf(scheme.onBackground, scheme.primary))),
    )
    Text(
        text = "Để người phiêu lãng, quên mình lãng du",
        style = MaterialTheme.typography.bodyMedium,
        color = scheme.onSurfaceVariant,
    )
}

@Composable
private fun ResumeCard(
    vi: Boolean,
    viewModel: HomeViewModel,
    playbackController: PlaybackController,
    onClick: () -> Unit
) {
    val snapshot by playbackController.snapshot.collectAsStateWithLifecycle()
    val track by remember(snapshot.currentUri) { viewModel.observeTrack(snapshot.currentUri) }
        .collectAsStateWithLifecycle(null)
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(18.dp, shape, ambientColor = scheme.primary.copy(alpha = .35f), spotColor = scheme.primary.copy(alpha = .45f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(scheme.primary, Color(0xFF8E5CF6), scheme.tertiary)))
            .clickable(onClick = onClick)
    ) {
        // Gloss: a bright sheen across the top half plus a hairline highlight on the rim.
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = .22f), .5f to Color.Transparent)))
        Box(Modifier.matchParentSize().border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .45f), Color.White.copy(alpha = .05f))), shape))
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val artShape = RoundedCornerShape(18.dp)
            if (track != null) {
                Artwork(id = track?.artworkId, viewModel = viewModel, modifier = Modifier.size(76.dp).shadow(10.dp, artShape).clip(artShape))
            } else {
                Box(Modifier.size(76.dp).clip(artShape).background(Color.White.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Text("♪", style = MaterialTheme.typography.displaySmall, color = Color.White)
                }
            }
            Column(Modifier.weight(1f)) {
                if (snapshot.currentTitle != null) {
                    Text((if (vi) "Nghe tiếp" else "Continue listening").uppercase(), color = Color.White.copy(alpha = .78f), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.5.sp))
                    Spacer(Modifier.height(2.dp))
                    Text(snapshot.currentTitle.orEmpty(), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(snapshot.currentArtist.orEmpty().ifBlank { if (vi) "Nghệ sĩ chưa rõ" else "Unknown artist" }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .82f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    snapshot.errorMessage?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Color(0xFFFFD8D8), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                } else {
                    Text(if (vi) "Chưa có nhạc" else "Nothing playing", color = Color.White, style = MaterialTheme.typography.titleLarge)
                    Text(if (vi) "Chọn một bài để bắt đầu" else "Pick a track to start", color = Color.White.copy(alpha = .78f), style = MaterialTheme.typography.bodyMedium)
                }
            }
            val enabled = snapshot.currentUri != null
            Box(
                Modifier
                    .size(52.dp)
                    .shadow(8.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (enabled) 1f else .5f))
                    .clickable(enabled = enabled) { if (snapshot.isPlaying) playbackController.pause() else playbackController.play() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (snapshot.isPlaying) tr("Tạm dừng", "Pause") else tr("Phát", "Play"), tint = scheme.primary, modifier = Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 4.dp, height = 18.dp).clip(RoundedCornerShape(2.dp)).background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary))))
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
private fun StatsSection(
    vi: Boolean,
    stats: List<hires.vppdangngoan.vthiresaudio.core.database.LibraryCategoryStats>,
    onRefresh: () -> Unit
) {
    SectionHeader(if (vi) "Thống kê thư viện" else "Library statistics") {
        TextButton(onClick = onRefresh) {
            Text(if (vi) "Làm mới" else "Refresh")
        }
    }

    val totalSize = stats.sumOf { it.sizeBytes ?: 0L }
    val totalTracks = stats.sumOf { it.trackCount }
    val totalAlbums = stats.sumOf { it.albumCount }
    val totalPlays = stats.sumOf { it.playCount ?: 0 }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryMetric(if (vi) "Bài hát" else "Tracks", totalTracks.toString(), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            SummaryMetric(if (vi) "Album" else "Albums", totalAlbums.toString(), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SummaryMetric(if (vi) "Dung lượng" else "Size", android.text.format.Formatter.formatFileSize(LocalContext.current, totalSize), MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            SummaryMetric(if (vi) "Lượt nghe" else "Plays", totalPlays.toString(), HiResGold, Modifier.weight(1f))
        }
        stats.forEach { stat ->
            StatRow(stat.category, stat.category, stat.sizeBytes ?: 0L, stat.trackCount, stat.albumCount, stat.playCount ?: 0, vi)
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = .16f), Color.Transparent)))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f), shape)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column {
            Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp), color = accent)
        }
    }
}

@Composable
private fun StatRow(nameVi: String, nameEn: String, size: Long, tracks: Int, albums: Int, plays: Int, vi: Boolean) {
    val context = LocalContext.current
    val sizeStr = android.text.format.Formatter.formatFileSize(context, size)

    val accent = when (nameEn.lowercase()) {
        "total" -> MaterialTheme.colorScheme.primary
        "hires" -> HiResGold
        "lossless" -> LosslessTeal
        "lossy" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(accent))
        Text(
            text = (if (vi) nameVi else nameEn).uppercase(),
            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
            color = accent,
            modifier = Modifier.weight(1f)
        )
        Column(horizontalAlignment = Alignment.End) {
            Text("$tracks ${if (vi) "bài" else "tracks"} • $albums ${if (vi) "album" else "albums"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text("$sizeStr • $plays ${if (vi) "lượt nghe" else "plays"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun LazyListScope.ListsSection(
    vi: Boolean,
    mostPlayed: List<TrackEntity>,
    recentlyAdded: List<TrackEntity>,
    recentlyPlayed: List<TrackEntity>,
    unplayed: List<TrackEntity>,
    recentlyAddedAlbums: List<RecentAlbum>,
    favorites: List<TrackEntity>,
    viewModel: HomeViewModel,
    onPlayTrack: (TrackEntity) -> Unit,
    onPlayAlbum: (RecentAlbum) -> Unit,
) {
    if (recentlyAddedAlbums.isNotEmpty()) item(key = "albums") {
        Column {
            AlbumListHorizontal(if (vi) "Album gần đây" else "Recent albums", recentlyAddedAlbums, viewModel, onPlayAlbum)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (mostPlayed.isNotEmpty()) item(key = "mostPlayed") {
        Column {
            TrackListHorizontal(if (vi) "Nghe nhiều nhất" else "Most played", mostPlayed, viewModel, onPlayTrack)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (recentlyAdded.isNotEmpty()) item(key = "recentlyAdded") {
        Column {
            TrackListHorizontal(if (vi) "Mới thêm" else "Recently added", recentlyAdded, viewModel, onPlayTrack)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (recentlyPlayed.isNotEmpty()) item(key = "recentlyPlayed") {
        Column {
            TrackListHorizontal(if (vi) "Nghe gần đây" else "Recently played", recentlyPlayed, viewModel, onPlayTrack)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (favorites.isNotEmpty()) item(key = "favorites") {
        Column {
            TrackListHorizontal(if (vi) "Yêu thích" else "Favorites", favorites, viewModel, onPlayTrack)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (unplayed.isNotEmpty()) item(key = "unplayed") {
        Column {
            TrackListHorizontal(if (vi) "Chưa nghe" else "Unplayed", unplayed, viewModel, onPlayTrack)
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun MediaTile(
    title: String,
    subtitle: String,
    artworkId: Long?,
    viewModel: HomeViewModel,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    val artShape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .width(size)
            // Square below: a round corner would cut the first letter of the subtitle.
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .clickable(onClick = onClick)
    ) {
        Box(Modifier.size(size).shadow(8.dp, artShape, spotColor = Color.Black.copy(alpha = .4f)).clip(artShape)) {
            Artwork(id = artworkId, viewModel = viewModel, modifier = Modifier.fillMaxSize())
            // Subtle bottom vignette + rim highlight make flat covers feel like glossy sleeves.
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(.6f to Color.Transparent, 1f to Color.Black.copy(alpha = .25f))))
            Box(Modifier.matchParentSize().border(1.dp, Color.White.copy(alpha = .10f), artShape))
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TrackListHorizontal(title: String, tracks: List<TrackEntity>, viewModel: HomeViewModel, onPlayTrack: (TrackEntity) -> Unit) {
    SectionHeader(title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(tracks, key = { it.uri }) { track ->
            MediaTile(track.title, track.artistName ?: track.albumArtist ?: tr("Không rõ nghệ sĩ", "Unknown artist"), track.artworkId, viewModel, 132.dp) { onPlayTrack(track) }
        }
    }
}

@Composable
private fun QuickPlaySection(
    vi: Boolean,
    recentlyAdded: List<TrackEntity>,
    mostPlayed: List<TrackEntity>,
    onPlayTracks: (List<TrackEntity>, Boolean) -> Unit,
) {
    val tracks = recentlyAdded.ifEmpty { mostPlayed }
    if (tracks.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = { onPlayTracks(tracks, false) },
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.weight(1f).height(50.dp),
        ) {
            Icon(Icons.Outlined.PlayArrow, null)
            Spacer(Modifier.width(4.dp))
            Text(if (vi) "Phát mới thêm" else "Play recent", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
        FilledTonalButton(
            onClick = { onPlayTracks(tracks, true) },
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 10.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.weight(1f).height(50.dp),
        ) {
            Icon(Icons.Outlined.Shuffle, null)
            Spacer(Modifier.width(4.dp))
            Text(if (vi) "Xáo trộn" else "Shuffle", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun AlbumListHorizontal(title: String, albums: List<RecentAlbum>, viewModel: HomeViewModel, onPlayAlbum: (RecentAlbum) -> Unit) {
    SectionHeader(title)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
        items(albums, key = { it.id }) { album ->
            MediaTile(album.title, album.artist ?: tr("Không rõ nghệ sĩ", "Unknown artist"), album.artworkId, viewModel, 160.dp) { onPlayAlbum(album) }
        }
    }
}

@Composable
private fun Artwork(id: Long?, viewModel: HomeViewModel, modifier: Modifier = Modifier) {
    val model by produceState(hires.vppdangngoan.vthiresaudio.core.database.ArtworkModels.cached(id), id) {
        value = viewModel.artworkModel(id)
    }

    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop
        )
    } else {
        Box(
            modifier = modifier.background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))),
            contentAlignment = Alignment.Center
        ) {
            Text("♪", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}
