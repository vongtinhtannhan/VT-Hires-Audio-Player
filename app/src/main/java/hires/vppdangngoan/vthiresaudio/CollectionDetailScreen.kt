package hires.vppdangngoan.vthiresaudio
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import hires.vppdangngoan.vthiresaudio.ui.theme.neumorphism


import android.os.Bundle

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import hires.vppdangngoan.vthiresaudio.MainViewModel
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.navArgument
import androidx.navigation.NavType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import hires.vppdangngoan.vthiresaudio.feature.library.playbackUri
import hires.vppdangngoan.vthiresaudio.feature.library.buildPlaybackQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavHostController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import hires.vppdangngoan.vthiresaudio.ui.theme.VTHiresAudioPlayerTheme
import hires.vppdangngoan.vthiresaudio.ui.theme.neumorphism
import hires.vppdangngoan.vthiresaudio.feature.home.HomeScreen
import hires.vppdangngoan.vthiresaudio.feature.library.LibraryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.HistoryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.FavoritesScreen
import hires.vppdangngoan.vthiresaudio.feature.library.StatisticsScreen
import hires.vppdangngoan.vthiresaudio.feature.player.NowPlayingScreen
import hires.vppdangngoan.vthiresaudio.feature.player.MiniPlayer
import hires.vppdangngoan.vthiresaudio.feature.player.QueueScreen
import hires.vppdangngoan.vthiresaudio.feature.player.LyricsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.AudioOutputScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSettingsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.OfflineCacheScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourcesScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourceScanWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.SmartCacheWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject


@Composable
fun CollectionDetailScreen(
    kind: String,
    value: String,
    controller: PlaybackController,
    vietnamese: Boolean = false,
    viewModel: MainViewModel = hiltViewModel()
) {
    val context = LocalContext.current

    androidx.compose.runtime.LaunchedEffect(kind, value) {
        viewModel.setCollectionQuery(kind, value)
    }

    val resolved by viewModel.collectionTracks.collectAsStateWithLifecycle()
    val displayTitle by produceState(if (kind == "folder") hires.vppdangngoan.vthiresaudio.core.database.LibraryFolderRef.parse(value)?.path?.trimEnd('/')?.substringAfterLast('/')?.ifBlank { "/" } ?: value else value, kind, value) {
        if (kind == "album_id") this.value = withContext(Dispatchers.IO) {
            value.toLongOrNull()?.let { hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(context).trackDao().findAlbumById(it)?.title }.orEmpty()
        }
    }


    val collectionArtworkBytes by produceState(initialValue = null as ByteArray?, key1 = resolved.firstOrNull()?.artworkId) {
        this.value = viewModel.loadArtworkBytes(resolved.firstOrNull()?.artworkId)
    }

    val collectionArtwork = produceState<android.graphics.Bitmap?>(initialValue = null, key1 = collectionArtworkBytes) {
        this.value = withContext(Dispatchers.Default) { BoundedArtworkDecoder.decode(collectionArtworkBytes, 1024) }
    }.value
    fun playAt(index: Int) {
        val requestedTracks = resolved
        if (requestedTracks.isEmpty()) return
        controller.playPreparedQueue {
            withContext(Dispatchers.Default) {
                val queue = buildPlaybackQueue(context, requestedTracks, index.coerceIn(requestedTracks.indices))
                queue.items to queue.startIndex
            }
        }
    }
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Card(
                Modifier.weight(.28f).fillMaxHeight(),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)),
            ) {
                Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .22f), Color.Transparent))).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                    Box(Modifier.size(130.dp).shadow(16.dp, RoundedCornerShape(20.dp), spotColor = Color.Black.copy(alpha = .5f)).clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = .18f)), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        if (collectionArtwork != null) androidx.compose.foundation.Image(collectionArtwork.asImageBitmap(), "Album artwork", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    Text(displayTitle, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(resolved.size.toString() + if (vietnamese) " bài hát" else " tracks", Modifier.padding(top = 4.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ playAt(0) }, enabled = resolved.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(48.dp), shape = androidx.compose.foundation.shape.CircleShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Outlined.PlayArrow, null); Text(if (vietnamese) "Phát tất cả" else "Play all", Modifier.padding(start = 8.dp)) }
                }
            }
            LazyColumn(Modifier.weight(.72f).fillMaxHeight(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)) {
                itemsIndexed(resolved, key = { _, t -> t.id }) { index, track ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { playAt(index) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text((index + 1).toString().padStart(2, "0"[0]), Modifier.width(32.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            val codecText = listOfNotNull(track.artistName ?: track.albumArtist, track.codec, track.bitDepth?.let { it.toString() + "bit" }, track.sampleRate?.let { (it/1000f).toString() + "kHz" }).joinToString(" • ")
                            Text(codecText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.26f), Color.Transparent)))) {
            Row(Modifier.fillMaxWidth().padding(top = 32.dp, start = 20.dp, end = 20.dp, bottom = 24.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                if (((kind == "album" || kind == "album_id") || kind == "artist" || kind == "artist_unknown" || kind == "folder") && resolved.isNotEmpty()) {
                    if (collectionArtwork != null) {
                        androidx.compose.foundation.Image(collectionArtwork.asImageBitmap(), null, Modifier.size(136.dp).shadow(18.dp, RoundedCornerShape(20.dp), spotColor = Color.Black.copy(alpha = .55f)).clip(RoundedCornerShape(20.dp)), contentScale = ContentScale.Crop)
                    } else {
                        Box(Modifier.size(136.dp).clip(RoundedCornerShape(20.dp)).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.tertiaryContainer))), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            Icon(Icons.Outlined.LibraryMusic, null, Modifier.size(60.dp), tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.width(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    val kindLabel = when (kind) {
                        "album", "album_id" -> "ALBUM"
                        "artist", "artist_unknown" -> if (vietnamese) "NGHỆ SĨ" else "ARTIST"
                        "genre", "genre_unknown" -> if (vietnamese) "THỂ LOẠI" else "GENRE"
                        "folder" -> if (vietnamese) "THƯ MỤC" else "FOLDER"
                        "year", "year_unknown" -> if (vietnamese) "NĂM" else "YEAR"
                        else -> kind.uppercase()
                    }
                    Text(kindLabel, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp)), color = MaterialTheme.colorScheme.primary)
                    Text(displayTitle, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(resolved.size.toString() + if (vietnamese) " bài hát" else " tracks", Modifier.padding(top = 4.dp, bottom = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { playAt(0) }, enabled = resolved.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(48.dp), shape = androidx.compose.foundation.shape.CircleShape, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)) { Icon(Icons.Outlined.PlayArrow, null); Text(if (vietnamese) "Phát tất cả" else "Play all", Modifier.padding(start = 8.dp)) }
                }
            }
        }

        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp)) {
            itemsIndexed(resolved, key = { _, t -> t.id }) { index, track ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).clickable { playAt(index) }.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text((index + 1).toString().padStart(2, "0"[0]), Modifier.width(36.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(track.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        val codecText = listOfNotNull(track.artistName ?: track.albumArtist, track.codec, track.bitDepth?.let { it.toString() + "bit" }, track.sampleRate?.let { (it/1000f).toString() + "kHz" }).joinToString(" • ")
                        Text(codecText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Text(track.durationMs?.let { "%d:%02d".format(it / 60_000, it / 1_000 % 60) } ?: "--:--", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
