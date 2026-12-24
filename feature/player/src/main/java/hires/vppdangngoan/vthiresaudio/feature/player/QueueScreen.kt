package hires.vppdangngoan.vthiresaudio.feature.player

import android.content.res.Configuration
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.QueueEntry
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun QueueDialog(
    queue: List<QueueEntry>,
    currentIndex: Int,
    isPlaying: Boolean,
    controller: PlaybackController,
    onDismiss: () -> Unit,
) {
    val queueState = androidx.compose.foundation.lazy.rememberLazyListState()
    val queueArtworks = rememberQueueArtworkModels(queue, queueState)
    androidx.compose.runtime.LaunchedEffect(queue, currentIndex) {
        val listIdx = queue.indexOfFirst { it.index == currentIndex }
        if (listIdx >= 0) queueState.scrollToItem(listIdx.coerceAtMost(queue.lastIndex))
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Đang phát · ${queue.size} bài", "Queue · ${queue.size} songs"), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, tr("Đóng", "Close")) }
                }
                LazyColumn(state = queueState, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxHeight(0.75f)) {
                    items(queue, key = { it.entryId }, contentType = { "queue" }) { entry ->
                        val active = entry.index == currentIndex
                        val state = if (isPlaying) tr("Đang phát", "Playing") else tr("Đã tạm dừng", "Paused")
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { if (!active) controller.skipToQueueItem(entry.index); onDismiss() }.semantics { selected = active; if (active) stateDescription = state }.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            QueueArtwork(queueArtworks[entry.mediaId], active, isPlaying)
                            Column(Modifier.weight(1f)) {
                                Text(entry.title ?: tr("Không rõ tên", "Unknown title"), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(entry.artist ?: "", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${entry.index + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QueueScreen(modifier: Modifier = Modifier, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    val queueState = androidx.compose.foundation.lazy.rememberLazyListState()
    val queueArtworks = rememberQueueArtworkModels(snapshot.queue, queueState)
    val queueScope = rememberCoroutineScope()
    LaunchedEffect(snapshot.currentUri, snapshot.currentIndex, snapshot.queue.isEmpty()) {
        val position = snapshot.queue.indexOfFirst { it.index == snapshot.currentIndex }
        if (position >= 0) queueState.scrollToItem((position - 1).coerceAtLeast(0))
    }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var queueItemHeightPx by remember { mutableStateOf(0) }
    DisposableEffect(ownedController) { onDispose { ownedController?.release() } }
    Column(
        modifier.fillMaxSize().padding(horizontal = if (isLandscape) 24.dp else 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column {
                Text(tr("Đang phát", "Playing"), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(tr("${snapshot.queue.size} bài hát", "${snapshot.queue.size} songs"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = snapshot.currentIndex >= 0 && snapshot.queue.isNotEmpty(), onClick = {
                val position = snapshot.queue.indexOfFirst { it.index == snapshot.currentIndex }
                if (position >= 0) queueScope.launch { queueState.scrollToItem((position - 1).coerceAtLeast(0)) }
            }) { Text(tr("Bài đang phát", "Current song")) }
            var queueMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { queueMenu = true }) { Icon(Icons.Outlined.MoreVert, tr("Tùy chọn danh sách", "Queue options"), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(expanded = queueMenu, onDismissRequest = { queueMenu = false }) {
                    DropdownMenuItem(text = { Text(tr("Xóa các bài đã phát", "Clear played songs")) }, enabled = snapshot.currentIndex > 0,
                        onClick = { controller.clearPlayedQueueItems(); queueMenu = false })
                    DropdownMenuItem(text = { Text(tr("Xóa toàn bộ danh sách", "Clear the whole queue")) }, enabled = snapshot.queue.isNotEmpty(),
                        onClick = { controller.clearQueue(); queueMenu = false })
                }
            }
        }
        if (snapshot.queue.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(tr("Chưa có bài hát trong danh sách", "The queue is empty"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (snapshot.queue.isNotEmpty()) LazyColumn(state = queueState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(snapshot.queue, key = { it.entryId }, contentType = { "queue" }) { entry ->
                val active = entry.index == snapshot.currentIndex
                val state = if (snapshot.isPlaying) tr("Đang phát", "Playing") else tr("Đã tạm dừng", "Paused")
                val reorder = tr("Nhấn giữ để đổi thứ tự bài hát", "Hold and drag to reorder")
                var swipeOffset by remember(entry.entryId) { mutableFloatStateOf(0f) }
                val swipeModifier = if (!active) Modifier.pointerInput(entry.entryId) { detectHorizontalDragGestures(onHorizontalDrag = { change, drag -> change.consume(); swipeOffset += drag }, onDragCancel = { swipeOffset = 0f }, onDragEnd = { if (swipeOffset < -140f) controller.removeQueueEntry(entry.entryId); swipeOffset = 0f }) } else Modifier
                val isDragging = draggingIndex == entry.index
                Card(
                    swipeModifier
                        .offset { IntOffset(swipeOffset.roundToInt(), if (isDragging) dragOffset.roundToInt() else 0) }
                        .zIndex(if (isDragging) 1f else 0f)
                        .fillMaxWidth()
                        .onSizeChanged { queueItemHeightPx = it.height }
                        .clickable { if (!active) controller.skipToQueueItem(entry.index) }
                        .semantics { selected = active; if (active) stateDescription = state },
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        QueueArtwork(queueArtworks[entry.mediaId], active, snapshot.isPlaying)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title ?: entry.mediaId, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(entry.artist ?: "", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text("${entry.index + 1}", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Box(
                            Modifier
                                .size(40.dp)
                                .semantics { contentDescription = reorder }
                                .pointerInput(entry.index, snapshot.queue.size, queueItemHeightPx) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = entry.index
                                            dragOffset = 0f
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffset = 0f
                                        },
                                        onDragEnd = {
                                            val from = draggingIndex
                                            if (from != null && queueItemHeightPx > 0) {
                                                val destination = (from + (dragOffset / queueItemHeightPx).roundToInt())
                                                    .coerceIn(0, snapshot.queue.lastIndex)
                                                if (destination != from) controller.moveQueueItem(from, destination)
                                            }
                                            draggingIndex = null
                                            dragOffset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) { Text("≡", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton(modifier = Modifier.size(40.dp), onClick = { if (active) pendingRemoval = entry.entryId else controller.removeQueueEntry(entry.entryId) }) { Icon(Icons.Outlined.Close, contentDescription = tr("Xóa khỏi danh sách phát", "Remove from queue"), modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        pendingRemoval?.let { entryId ->
            AlertDialog(onDismissRequest = { pendingRemoval = null }, title = { Text(tr("Xóa bài đã chọn?", "Remove this song?")) }, text = { Text(tr("Bài này sẽ được xóa khỏi danh sách phát.", "It will be removed from the queue.")) }, confirmButton = { Button(onClick = { controller.removeQueueEntry(entryId); pendingRemoval = null }) { Text(tr("Xóa", "Remove")) } }, dismissButton = { Button(onClick = { pendingRemoval = null }) { Text(tr("Hủy", "Cancel")) } })
        }
    }
}
