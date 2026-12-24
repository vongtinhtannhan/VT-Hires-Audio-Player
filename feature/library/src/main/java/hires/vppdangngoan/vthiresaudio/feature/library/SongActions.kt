package hires.vppdangngoan.vthiresaudio.feature.library

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.core.database.asDomain
import hires.vppdangngoan.vthiresaudio.feature.player.AddToPlaylistDialog
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import hires.vppdangngoan.vthiresaudio.source.navidrome.enqueueNavidromeDownload
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What can be done with one song or with a selection of them, in the order they were chosen. */
class SongActions internal constructor(private val context: Context, private val player: PlaybackController, private val scope: CoroutineScope, private val vi: Boolean) {
    private val dao = MusicDatabaseProvider.get(context).trackDao()
    internal var playlistFor by mutableStateOf<List<Long>?>(null)
    internal var removal by mutableStateOf<LibraryRemovalRequest?>(null)

    fun playNext(ids: List<Long>) = queue(ids, next = true)
    fun addToQueue(ids: List<Long>) = queue(ids, next = false)
    fun addToPlaylist(ids: List<Long>) { if (ids.isNotEmpty()) playlistFor = ids }

    private fun queue(ids: List<Long>, next: Boolean) {
        scope.launch {
            val items = withContext(Dispatchers.Default) { buildPlaybackQueue(context, dao.tracksInOrder(ids.take(MAX_QUEUED)).map { it.asDomain() }, 0).items }
            if (items.isEmpty()) { say("Không mở được bài hát đã chọn.", "Could not open the chosen songs."); return@launch }
            withContext(Dispatchers.Main) { if (next) player.playNext(items) else player.addToQueue(items) }
            if (next) say("${items.size} bài sẽ phát tiếp theo", "${items.size} to play next") else say("Đã thêm ${items.size} bài vào hàng đợi", "${items.size} added to the queue")
        }
    }

    fun setFavorite(ids: List<Long>, favorite: Boolean) {
        scope.launch { dao.setFavorites(ids, favorite) }
    }

    /** Navidrome songs that are not on this device yet; other sources have nothing to download. */
    fun download(ids: List<Long>) {
        scope.launch {
            val started = withContext(Dispatchers.IO) {
                val manager = NavidromeDownloadManager(context)
                dao.tracksInOrder(ids).filter { it.uri.startsWith(NAVIDROME) && manager.cachedFile(it.uri.removePrefix(NAVIDROME)) == null }
                    .onEach { enqueueNavidromeDownload(context, it.uri.removePrefix(NAVIDROME), it.title, it.artistName ?: it.albumArtist) }.size
            }
            if (started == 0) say("Không có bài Navidrome nào cần tải.", "No Navidrome song needs downloading.") else say("Đang tải $started bài", "Downloading $started")
        }
    }

    fun exclude(ids: List<Long>) {
        scope.launch {
            val tracks = dao.tracksInOrder(ids)
            if (tracks.isNotEmpty()) removal = LibraryRemovalRequest(tracks.singleOrNull()?.title ?: if (vi) "${tracks.size} bài hát" else "${tracks.size} songs", tracks, folder = false)
        }
    }

    private suspend fun say(vietnamese: String, english: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, if (vi) vietnamese else english, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        /** Same limit as playing the whole library. */
        const val MAX_QUEUED = 3_000
    }
}

private const val NAVIDROME = "navidrome://"

/** Actions together with the dialogs they need. [onDone] runs after a dialog changed something. */
@Composable
fun rememberSongActions(player: PlaybackController, vi: Boolean, onDone: () -> Unit = {}): SongActions {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val actions = remember(context, player, vi) { SongActions(context, player, scope, vi) }
    actions.playlistFor?.let { ids -> AddToPlaylistDialog(ids, onDismiss = { actions.playlistFor = null }, onAdded = onDone) }
    actions.removal?.let { request ->
        LibraryRemovalDialog(request, vi, onDismiss = { actions.removal = null }) { uris ->
            player.removeQueueItemsByMediaId(uris.toHashSet())
            onDone()
        }
    }
    return actions
}

/** The ⋮ menu of one song, the same in every list. */
@Composable
fun SongMenuButton(id: Long, title: String, uri: String, isFavorite: Boolean, actions: SongActions, vi: Boolean) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, if (vi) "Tùy chọn bài hát $title" else "Song options $title", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        DropdownMenu(menu, { menu = false }) {
            @Composable fun entry(icon: ImageVector, label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { menu = false; action() }, leadingIcon = { Icon(icon, null) })
            val ids = listOf(id)
            entry(Icons.AutoMirrored.Filled.PlaylistPlay, if (vi) "Phát tiếp theo" else "Play next") { actions.playNext(ids) }
            entry(Icons.AutoMirrored.Filled.QueueMusic, if (vi) "Thêm vào hàng đợi" else "Add to queue") { actions.addToQueue(ids) }
            entry(Icons.Default.Favorite, if (isFavorite) (if (vi) "Bỏ yêu thích" else "Remove from favorites") else (if (vi) "Yêu thích" else "Add to favorites")) { actions.setFavorite(ids, !isFavorite) }
            entry(Icons.AutoMirrored.Filled.PlaylistAdd, if (vi) "Thêm vào playlist" else "Add to playlist") { actions.addToPlaylist(ids) }
            entry(Icons.Default.VisibilityOff, if (vi) "Loại khỏi thư viện" else "Exclude from library") { actions.exclude(ids) }
            if (uri.startsWith(NAVIDROME)) {
                // Checked off the main thread: it touches the download cache on disk.
                val context = LocalContext.current
                val cached by produceState<Boolean?>(null, uri) {
                    value = withContext(Dispatchers.IO) { NavidromeDownloadManager(context).cachedFile(uri.removePrefix(NAVIDROME)) != null }
                }
                if (cached == false) entry(Icons.Default.Download, if (vi) "Tải về" else "Download") { actions.download(ids) }
            }
        }
    }
}

/** Replaces the page header while songs are selected. */
@Composable
fun SelectionBar(selected: List<Long>, actions: SongActions, canDownload: Boolean, vi: Boolean, onSelectAll: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    var menu by remember { mutableStateOf(false) }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClear) { Icon(Icons.Default.Clear, if (vi) "Bỏ chọn" else "Clear selection") }
            Text(if (vi) "Đã chọn ${selected.size}" else "${selected.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onSelectAll) { Icon(Icons.Default.SelectAll, if (vi) "Chọn tất cả" else "Select all") }
            IconButton({ actions.addToPlaylist(selected) }) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, if (vi) "Thêm vào playlist" else "Add to playlist") }
            IconButton({ actions.addToQueue(selected); onClear() }) { Icon(Icons.AutoMirrored.Filled.QueueMusic, if (vi) "Thêm vào hàng đợi" else "Add to queue") }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, if (vi) "Thao tác khác với các bài đã chọn" else "More actions for the selection") }
                DropdownMenu(menu, { menu = false }) {
                    @Composable fun entry(icon: ImageVector, label: String, action: () -> Unit) = DropdownMenuItem({ Text(label) }, { menu = false; action() }, leadingIcon = { Icon(icon, null) })
                    entry(Icons.AutoMirrored.Filled.PlaylistPlay, if (vi) "Phát tiếp theo" else "Play next") { actions.playNext(selected); onClear() }
                    entry(Icons.Default.Favorite, if (vi) "Yêu thích" else "Add to favorites") { actions.setFavorite(selected, true); onClear() }
                    if (canDownload) entry(Icons.Default.Download, if (vi) "Tải về" else "Download") { actions.download(selected); onClear() }
                    entry(Icons.Default.VisibilityOff, if (vi) "Loại khỏi thư viện" else "Exclude from library") { actions.exclude(selected) }
                }
            }
        }
    }
}
