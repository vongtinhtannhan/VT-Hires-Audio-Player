package hires.vppdangngoan.vthiresaudio.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.feature.player.tr

@Composable
fun HistoryScreen(modifier: Modifier = Modifier) {
    TrackListScreen(tr("GẦN ĐÂY", "RECENT"), tr("Lịch sử", "History"), modifier) { MusicDatabaseProvider.get(LocalContext.current).trackDao().observeHistory().collectAsStateWithLifecycle(emptyList()).value }
}

@Composable
fun FavoritesScreen(modifier: Modifier = Modifier) {
    TrackListScreen(tr("BỘ SƯU TẬP", "COLLECTION"), tr("Yêu thích", "Favorites"), modifier) { MusicDatabaseProvider.get(LocalContext.current).trackDao().observeFavorites().collectAsStateWithLifecycle(emptyList()).value }
}

@Composable
private fun TrackListScreen(overline: String, title: String, modifier: Modifier, tracks: @Composable () -> List<TrackEntity>) {
    val items = tracks()
    val scheme = MaterialTheme.colorScheme
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(overline, style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = scheme.primary)
            Text(title, style = MaterialTheme.typography.headlineLarge, color = scheme.onBackground)
            Text(tr("${items.size} bài hát", "${items.size} songs"), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
        }
        if (items.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("♫", style = MaterialTheme.typography.displayMedium, color = scheme.primary)
                Text(tr("Chưa có gì ở đây", "Nothing here yet"), style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            }
        }
        itemsIndexed(items, key = { _, it -> it.id }) { index, track -> TrackListRow(index, track) }
    }
}

@Composable
private fun TrackListRow(index: Int, track: TrackEntity) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scheme.surfaceContainerLow)
            .border(1.dp, scheme.outlineVariant.copy(alpha = .5f), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(scheme.primary.copy(alpha = .22f), scheme.tertiary.copy(alpha = .12f)))),
            contentAlignment = Alignment.Center,
        ) { Text("${index + 1}", style = MaterialTheme.typography.labelLarge, color = scheme.primary) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(track.artistName ?: track.albumArtist, track.codec?.substringAfterLast('/')?.uppercase()).joinToString(" · ")
            if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        track.durationMs?.let { Text("%d:%02d".format(it / 60_000, it / 1_000 % 60), style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant) }
    }
}
