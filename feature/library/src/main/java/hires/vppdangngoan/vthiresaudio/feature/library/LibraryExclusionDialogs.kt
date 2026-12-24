package hires.vppdangngoan.vthiresaudio.feature.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class LibraryRemovalRequest(val label: String, val tracks: List<TrackEntity>, val folder: Boolean)

@Composable
internal fun LibraryRemovalDialog(request: LibraryRemovalRequest, vi: Boolean, onDismiss: () -> Unit, onExcluded: (List<String>) -> Unit) {
    val context = LocalContext.current
    val dao = remember(context) { MusicDatabaseProvider.get(context).libraryExclusionDao() }
    val scope = rememberCoroutineScope()
    var busy by remember(request) { mutableStateOf(false) }
    var failed by remember(request) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (vi) "Loại khỏi thư viện?" else "Exclude from library?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (request.folder) "${request.label} · ${request.tracks.size} ${if (vi) "bài hát" else "songs"}" else request.label)
                Text(if (vi) "Tệp nhạc, playlist, yêu thích và lịch sử được giữ nguyên. Các bài này sẽ ẩn và không tự hiện lại khi quét. Bạn có thể khôi phục trong Mục đã loại."
                    else "Files, playlists, favorites and history are preserved. These songs stay hidden after scans. Restore them from Excluded items.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(if (vi) "Không thể cập nhật thư viện. Hãy thử lại." else "Could not update the library. Please try again.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                failed = false
                scope.launch {
                    try {
                        val uris = if (request.folder) dao.excludeFolders(request.tracks) else dao.excludeTracksById(request.tracks.map { it.id })
                        // The player accepts calls from the main thread only.
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onExcluded(uris); onDismiss() }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(context, "library-exclusion", android.util.Log.getStackTraceString(error).take(1_500)); failed = true }
                    finally { busy = false }
                }
            }) { Text(if (vi) "Loại khỏi thư viện" else "Exclude from library") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(if (vi) "Hủy" else "Cancel") } },
    )
}

@Composable
internal fun LibraryExclusionsDialog(vi: Boolean, sourceNames: Map<Long, String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dao = remember(context) { MusicDatabaseProvider.get(context).libraryExclusionDao() }
    val rules by dao.observeAll().collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(if (vi) "Mục đã loại" else "Excluded items") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (vi) "Khôi phục để cho phép các bài hiện lại trong thư viện." else "Restore an item to show its songs in the library again.")
                if (rules.isEmpty()) Text(if (vi) "Chưa có mục nào bị loại." else "No excluded items.")
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    items(rules, key = { "${it.sourceId}:${it.kind}:${it.key}" }) { rule ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rule.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val kind = if (rule.kind == "folder") { if (vi) "Thư mục" else "Folder" } else if (rule.kind == hires.vppdangngoan.vthiresaudio.core.database.SKIPPED_SOUND) { if (vi) "Nhạc chuông hoặc file ngắn" else "Ringtone or short file" } else { if (vi) "Bài hát" else "Song" }
                                Text("$kind · ${sourceNames[rule.sourceId].orEmpty()}", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(enabled = !busy, onClick = {
                                busy = true
                                failed = false
                                scope.launch {
                                    try { dao.allowAgain(rule) }
                                    catch (cancelled: CancellationException) { throw cancelled }
                                    catch (error: Exception) { hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(context, "library-exclusion", android.util.Log.getStackTraceString(error).take(1_500)); failed = true }
                                    finally { busy = false }
                                }
                            }) { Icon(Icons.Default.Restore, if (vi) "Khôi phục ${rule.label}" else "Restore ${rule.label}") }
                        }
                    }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(if (vi) "Không thể khôi phục. Hãy thử lại." else "Could not restore. Please try again.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(if (vi) "Đóng" else "Close") } },
    )
}
