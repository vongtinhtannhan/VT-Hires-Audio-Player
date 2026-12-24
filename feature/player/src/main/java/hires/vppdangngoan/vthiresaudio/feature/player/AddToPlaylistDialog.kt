package hires.vppdangngoan.vthiresaudio.feature.player

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.launchLibraryMutation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Puts [trackIds], in order, into an existing playlist or a new one. [onAdded] runs only on success. */
@Composable
fun AddToPlaylistDialog(trackIds: List<Long>, onDismiss: () -> Unit, onAdded: () -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    val dao = remember(context) { MusicDatabaseProvider.get(context).playlistDao() }
    val playlists by dao.observeAll().collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val vi = LocalVietnamese.current ?: hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.isVietnamese(context)
    fun save(playlistName: String, write: suspend () -> Int) {
        if (busy) return
        busy = true
        scope.launchLibraryMutation {
            val added = runCatching { withContext(Dispatchers.IO) { write() } }.getOrNull()
            withContext(Dispatchers.Main) {
                val message = when {
                    added == null -> if (vi) "Không lưu được vào playlist." else "Could not save to the playlist."
                    added == 0 -> if (vi) "Đã có sẵn trong “$playlistName”." else "Already in “$playlistName”."
                    else -> if (vi) "Đã thêm $added bài vào “$playlistName”." else "Added $added ${if (added == 1) "song" else "songs"} to “$playlistName”."
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                busy = false
                if (added != null) { onAdded(); onDismiss() }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Thêm vào playlist", "Add to playlist")) },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true, label = { Text(tr("Playlist mới", "New playlist")) })
                    IconButton({ val title = name.trim(); save(title) { dao.createWithTracks(title, trackIds); trackIds.distinct().size } }, enabled = name.isNotBlank() && !busy) {
                        Icon(Icons.Outlined.Add, tr("Tạo playlist và thêm", "Create playlist and add"))
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 8.dp)) {
                    items(playlists.orEmpty(), key = { it.id }) { playlist ->
                        Text(playlist.name, Modifier.fillMaxWidth().clickable(enabled = !busy) { save(playlist.name) { dao.appendTracks(playlist.id, trackIds) } }.padding(vertical = 14.dp, horizontal = 4.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tr("Đóng", "Close")) } },
    )
}
