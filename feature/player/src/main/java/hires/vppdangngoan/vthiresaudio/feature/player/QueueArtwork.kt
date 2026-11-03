package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.debounce
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.QueueEntry
import java.io.File
import kotlinx.coroutines.withContext

/** One observable query for the visible viewport, rather than one query per row. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@Composable
internal fun rememberQueueArtworkModels(queue: List<QueueEntry>, state: LazyListState): Map<String, Any?> {
    val context = LocalContext.current
    val dao = remember(context) { MusicDatabaseProvider.get(context).artworkDao() }
    val models by produceState<Map<String, Any?>>(emptyMap(), queue, state, dao) {
        snapshotFlow {
            state.layoutInfo.visibleItemsInfo.mapNotNull { queue.getOrNull(it.index)?.mediaId }.distinct()
        }.distinctUntilChanged().debounce(80).flatMapLatest { visible ->
            if (visible.isEmpty()) flowOf(emptyList()) else dao.observeForTracks(visible)
        }.map { rows ->
            rows.associate { row ->
                val image = row.thumbnailPath?.let(::File)?.takeIf { it.exists() }
                    ?: row.filePath?.let(::File)?.takeIf { it.exists() }
                row.trackUri to image
            }
        }.distinctUntilChanged().flowOn(Dispatchers.IO).collect { updates ->
            value = mergeQueueArtworkModels(value, updates)
        }
    }
    return models
}

internal fun mergeQueueArtworkModels(
    current: Map<String, Any?>,
    updates: Map<String, Any?>,
    capacity: Int = 256,
): Map<String, Any?> {
    if (capacity <= 0) return emptyMap()
    val merged = LinkedHashMap(current)
    updates.forEach { (uri, model) ->
        merged.remove(uri)
        merged[uri] = model
    }
    while (merged.size > capacity) {
        val oldest = merged.keys.iterator()
        if (oldest.hasNext()) {
            oldest.next()
            oldest.remove()
        }
    }
    return merged
}

/** Images are decorative; the row already announces its title, artist and play state. */
@Composable
internal fun QueueArtwork(model: Any?, active: Boolean, playing: Boolean) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.MusicNote, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        if (model != null) {
            AsyncImage(model = model, contentDescription = null,
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        if (active) {
            Box(
                Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(topStart = 6.dp))
                    .background(MaterialTheme.colorScheme.primary).padding(2.dp),
            ) {
                Icon(if (playing) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}
