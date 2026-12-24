package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class NowPlayingMenuItem { INFO, ADD_TO_PLAYLIST, EDIT_DETAILS, CHANGE_COVER, FULLSCREEN_LYRICS, FIND_LYRICS, SYNC_LYRICS, TRANSLATE_LYRICS, SLEEP_TIMER, QUEUE }

/** The "More" menu, grouped by what it acts on: the song, its lyrics, or playback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NowPlayingMenuSheet(title: String?, trackKnown: Boolean, hasLyrics: Boolean, hasTimedLyrics: Boolean, hasQueue: Boolean, sleepLabel: String?, onDismiss: () -> Unit, onItem: (NowPlayingMenuItem) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        @Composable fun group(name: String) = Text(name, Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        @Composable fun item(item: NowPlayingMenuItem, icon: ImageVector, label: String, enabled: Boolean = true, detail: String? = null) = ListItem(
            headlineContent = { Text(label) }, leadingContent = { Icon(icon, null) }, trailingContent = detail?.let { { Text(it, color = MaterialTheme.colorScheme.primary) } },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable(enabled = enabled) { onItem(item) }.alpha(if (enabled) 1f else .38f),
        )
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (title != null) Text(title, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            group(tr("Bài hát", "Song"))
            item(NowPlayingMenuItem.INFO, Icons.Outlined.Info, tr("Thông tin ca khúc", "Song details"))
            item(NowPlayingMenuItem.ADD_TO_PLAYLIST, Icons.AutoMirrored.Outlined.PlaylistAdd, tr("Thêm vào playlist", "Add to playlist"), trackKnown)
            item(NowPlayingMenuItem.EDIT_DETAILS, Icons.Outlined.Edit, tr("Sửa tên, nghệ sĩ, album…", "Edit title, artist, album…"), trackKnown)
            item(NowPlayingMenuItem.CHANGE_COVER, Icons.Outlined.Image, tr("Đổi ảnh bìa", "Change cover"), trackKnown)
            group(tr("Lời", "Lyrics"))
            item(NowPlayingMenuItem.FULLSCREEN_LYRICS, Icons.Outlined.Fullscreen, tr("Lời toàn màn hình", "Full-screen lyrics"), hasTimedLyrics)
            item(NowPlayingMenuItem.FIND_LYRICS, Icons.Outlined.Search, tr("Tìm lời khác", "Find other lyrics"))
            item(NowPlayingMenuItem.SYNC_LYRICS, Icons.Outlined.Sync, tr("Chỉnh lời sớm hoặc trễ", "Shift lyrics earlier or later"), hasTimedLyrics)
            item(NowPlayingMenuItem.TRANSLATE_LYRICS, Icons.Outlined.Translate, tr("Dịch lại bằng Google", "Translate with Google again"), hasLyrics)
            group(tr("Phát", "Playback"))
            item(NowPlayingMenuItem.SLEEP_TIMER, Icons.Outlined.Bedtime, tr("Hẹn giờ ngủ", "Sleep timer"), detail = sleepLabel)
            item(NowPlayingMenuItem.QUEUE, Icons.AutoMirrored.Outlined.QueueMusic, tr("Hàng đợi", "Queue"), hasQueue)
        }
    }
}
