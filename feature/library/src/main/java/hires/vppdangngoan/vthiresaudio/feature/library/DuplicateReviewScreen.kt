package hires.vppdangngoan.vthiresaudio.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.core.database.DuplicateCandidate
import hires.vppdangngoan.vthiresaudio.core.database.DuplicateFinder
import hires.vppdangngoan.vthiresaudio.core.database.DuplicateGroup
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private data class DuplicateReport(val groups: List<DuplicateGroup>, val sourceNames: Map<Long, String>)

/** Short quality line such as "FLAC · 24-bit · 96 kHz · 2800 kbps · 85.4 MB". */
internal fun duplicateQualityLabel(track: DuplicateCandidate): String = listOfNotNull(
    track.codec?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() },
    track.bitDepth?.takeIf { it > 0 }?.let { "$it-bit" },
    track.sampleRate?.takeIf { it > 0 }?.let { rate -> "${(rate / 1000.0).toString().removeSuffix(".0")} kHz" },
    track.bitrate?.takeIf { it > 0 }?.let { "$it kbps" },
    track.fileSize?.takeIf { it > 0 }?.let { "%.1f MB".format(Locale.ROOT, it / 1_048_576.0) },
).joinToString(" · ").ifBlank { "?" }

/**
 * Lists songs stored more than once and lets the user hide the extra copies. Hiding uses the
 * library exclusion rules, so nothing is deleted and every copy can be restored from "Excluded items".
 */
@Composable
fun DuplicateReviewScreen(vietnamese: Boolean) {
    val vi = vietnamese
    val context = LocalContext.current
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var report by remember { mutableStateOf<DuplicateReport?>(null) }
    var failed by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<DuplicateGroup?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        report = null
        failed = false
        try {
            val loaded = withContext(Dispatchers.IO) {
                val candidates = database.trackDao().duplicateCandidates()
                val names = database.musicSourceDao().getAll().associate { it.id to it.name }
                candidates to names
            }
            val groups = withContext(Dispatchers.Default) { DuplicateFinder.find(loaded.first) }
            report = DuplicateReport(groups, loaded.second)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true }
    }

    fun hide(ids: List<Long>) {
        if (busy || ids.isEmpty()) return
        busy = true
        scope.launch {
            try { withContext(Dispatchers.IO) { database.libraryExclusionDao().excludeTracksById(ids) }; refresh++ }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { failed = true }
            finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (vi) "THƯ VIỆN" else "LIBRARY", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(if (vi) "Bài trùng" else "Duplicate songs", style = MaterialTheme.typography.headlineLarge)
        Text(
            if (vi) "Các bài có cùng tên, nghệ sĩ và độ dài (lệch tối đa 2 giây). Bản live, remix không bị coi là trùng. Ẩn một bản không xóa file; khôi phục trong Thư viện › Mục đã loại."
            else "Songs with the same title, artist and length (within 2 seconds). Live and remix versions are not treated as duplicates. Hiding a copy never deletes a file; restore it from Library › Excluded items.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val current = report
        when {
            failed -> {
                Text(if (vi) "Không thể kiểm tra thư viện." else "Could not check the library.", color = MaterialTheme.colorScheme.error)
                OutlinedButton({ refresh++ }) { Text(if (vi) "Thử lại" else "Retry") }
            }
            current == null -> Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            current.groups.isEmpty() -> Text(if (vi) "Không tìm thấy bài trùng." else "No duplicates found.", style = MaterialTheme.typography.titleMedium)
            else -> {
                val extra = current.groups.sumOf { it.others.size }
                Text(if (vi) "${current.groups.size} nhóm · $extra bản có thể ẩn" else "${current.groups.size} groups · $extra copies can be hidden", style = MaterialTheme.typography.titleSmall)
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(current.groups, key = { it.best.id }) { group ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(group.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(group.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                group.tracks.forEachIndexed { index, track ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                (if (index == 0) (if (vi) "Giữ · " else "Keep · ") else "") + duplicateQualityLabel(track),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                (current.sourceNames[track.sourceId]?.let { "$it · " }.orEmpty()) + track.uri.substringAfterLast('/').substringAfterLast("%2F"),
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (index > 0) IconButton(enabled = !busy, onClick = { hide(listOf(track.id)) }) {
                                            Icon(Icons.Outlined.VisibilityOff, if (vi) "Ẩn bản này" else "Hide this copy")
                                        }
                                    }
                                }
                                Spacer(Modifier.width(1.dp))
                                OutlinedButton(enabled = !busy, onClick = { confirm = group }) {
                                    Text(if (vi) "Ẩn ${group.others.size} bản còn lại" else "Hide the other ${group.others.size}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirm?.let { group ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (vi) "Ẩn các bản còn lại?" else "Hide the other copies?") },
            text = {
                Text(if (vi) "Giữ bản ${duplicateQualityLabel(group.best)} của “${group.title}” và ẩn ${group.others.size} bản khác. File, playlist và lịch sử không bị xóa."
                else "Keep the ${duplicateQualityLabel(group.best)} copy of “${group.title}” and hide ${group.others.size} other(s). Files, playlists and history are not deleted.")
            },
            confirmButton = { TextButton({ hide(group.others.map { it.id }); confirm = null }) { Text(if (vi) "Ẩn" else "Hide") } },
            dismissButton = { TextButton({ confirm = null }) { Text(if (vi) "Hủy" else "Cancel") } },
        )
    }
}
