package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.FilledTonalButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.core.database.launchLibraryMutation
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun TrackInfoDialog(
    track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity?,
    albumTitle: String?,
    artistName: String?,
    snapshot: hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackSnapshot,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth(0.94f), shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .14f), Color.Transparent))).padding(22.dp)) {
                Text(tr("THÔNG TIN CA KHÚC", "SONG DETAILS"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(track?.title ?: snapshot.currentTitle ?: tr("Chưa có thông tin", "No details"), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                Text(listOfNotNull(artistName ?: track?.albumArtist ?: snapshot.currentArtist, albumTitle).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    InfoSection(tr("ĐƯỜNG ÂM THANH", "AUDIO PATH")) {
                        InfoRow(tr("Nguồn", "Source"), snapshot.sourceLabel ?: tr("Chưa xác định", "Unknown"))
                        InfoRow(tr("Trạng thái", "Status"), snapshot.transportLabel ?: tr("Chưa xác định", "Unknown"))
                        InfoRow(tr("Thiết bị dự kiến", "Expected device"), snapshot.outputDevice ?: tr("Chưa xác định", "Unknown"))
                        InfoRow(tr("Định dạng đầu ra", "Output format"), tr("Android chưa xác minh", "Not verified by Android"))
                        Text(tr("Thông số nguồn lấy từ metadata bài hát. Thiết bị dự kiến có thể khác tuyến đang phát; Android chưa xác nhận định dạng thực tế tại DAC.", "Source values come from the song's metadata. The expected device may differ from the one playing; Android does not confirm the actual format at the DAC."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (track == null) {
                        InfoSection(tr("ĐỊNH DẠNG NGUỒN · METADATA", "SOURCE FORMAT · METADATA")) {
                            InfoRow(tr("Định dạng", "Format"), snapshot.codec ?: tr("Chưa xác định", "Unknown"))
                            InfoRow("Sample rate", snapshot.sampleRate?.let { "$it Hz" } ?: tr("Chưa xác định", "Unknown"))
                            InfoRow("Bit depth", snapshot.bitDepth?.let { "$it bit" } ?: tr("Chưa xác định", "Unknown"))
                            InfoRow("Bitrate", snapshot.bitrate?.let { "$it kbps" } ?: tr("Chưa xác định", "Unknown"))
                        }
                    }
                    if (track != null) {
                        InfoSection(tr("BÀI HÁT", "SONG")) {
                            InfoRow(tr("Nghệ sĩ", "Artist"), artistName ?: track.albumArtist ?: "—")
                            InfoRow("Album", albumTitle ?: "—")
                            InfoRow(tr("Thể loại", "Genre"), track.genre ?: "—")
                            InfoRow(tr("Năm", "Year"), track.year?.toString() ?: "—")
                            InfoRow("Track / Disc", listOfNotNull(track.trackNumber?.toString(), track.discNumber?.toString()).joinToString(" / ").ifBlank { "—" })
                        }
                        InfoSection(tr("ĐỊNH DẠNG NGUỒN · METADATA", "SOURCE FORMAT · METADATA")) {
                            InfoRow(tr("Định dạng", "Format"), track.codec ?: "—")
                            InfoRow(tr("Thời lượng", "Length"), formatTime(track.durationMs ?: 0L))
                            InfoRow(tr("Dung lượng", "Size"), formatBytes(track.fileSize))
                            InfoRow("Bitrate", track.bitrate?.let { "${it} kbps" } ?: "—")
                            InfoRow("Sample rate", track.sampleRate?.let { "$it Hz" } ?: "—")
                            InfoRow(tr("Bit depth / kênh", "Bit depth / channels"), listOfNotNull(track.bitDepth?.let { "$it bit" }, track.channels?.let { "$it ch" }).joinToString(" · ").ifBlank { "—" })
                        }
                        InfoSection(tr("NGUỒN & TRẠNG THÁI", "SOURCE & STATUS")) {
                            InfoRow(tr("Đường dẫn", "Path"), track.uri)
                            InfoRow(tr("Thư mục", "Folder"), track.folder ?: "—")
                            InfoRow(tr("Nguồn", "Source"), "#${track.sourceId}")
                            InfoRow(tr("Ảnh bìa / Lời", "Cover / Lyrics"), "${if (track.artworkId != null) tr("Có", "Yes") else tr("Không", "No")} / ${if (track.lyricsId != null) tr("Có", "Yes") else tr("Không", "No")}")
                            InfoRow(tr("Yêu thích / lượt phát", "Favorite / plays"), "${if (track.isFavorite) tr("Có", "Yes") else tr("Không", "No")} · ${track.playCount}")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) { Button(onClick = onDismiss, shape = RoundedCornerShape(50)) { Text(tr("Đóng", "Close")) } }
            }
        }
    }
}

@Composable
internal fun CoverEditorDialog(title: String, artist: String, onSearch: () -> Unit, onPick: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Đổi ảnh bìa", "Change cover")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$title\n$artist", style = MaterialTheme.typography.titleMedium)
                Text(tr("Chọn ảnh cover mới để lưu vào cache và cập nhật ngay cho bài hát này.", "Pick a new cover image; it is saved in the app and used for this song right away."), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onSearch, modifier = Modifier.fillMaxWidth()) { Text(tr("Tìm cover trên mạng", "Search the web for a cover")) }
                Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text(tr("Thay cover từ máy", "Choose an image from this device")) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Đóng", "Close")) } },
    )
}

@Composable
internal fun MetadataEditorDialog(track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity, database: hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf((track.artistName ?: track.albumArtist).orEmpty()) }
    var albumArtist by remember { mutableStateOf(track.albumArtist.orEmpty()) }
    LaunchedEffect(track.artistId) {
        artist = withContext(Dispatchers.IO) { track.artistId?.let { database.trackDao().findArtistById(it)?.name } } ?: track.albumArtist.orEmpty()
    }
    var genre by remember { mutableStateOf(track.genre.orEmpty()) }
    var year by remember { mutableStateOf(track.year?.toString().orEmpty()) }
    var trackNo by remember { mutableStateOf(track.trackNumber?.toString().orEmpty()) }
    var discNo by remember { mutableStateOf(track.discNumber?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Sửa thông tin bài hát", "Edit song details")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Lưu riêng trong ứng dụng; giữ thông tin đã sửa khi quét hoặc đồng bộ lại.", "Saved in the app only, and kept when the library is scanned or synced again."))
                if (track.metadataEdited) TextButton(onClick = { scope.launchLibraryMutation {
                    database.trackDao().clearMetadataOverride(track.id)
                    onDismiss()
                } }) { Text(tr("Dùng lại thông tin từ nguồn ở lần quét tiếp theo", "Use the source's details again at the next scan")) }
                OutlinedTextField(title, { title = it }, label = { Text(tr("Tên bài hát", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text(tr("Nghệ sĩ biểu diễn", "Performing artist")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(albumArtist, { albumArtist = it }, label = { Text(tr("Nghệ sĩ album", "Album artist")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(genre, { genre = it }, label = { Text(tr("Thể loại", "Genre")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text(tr("Năm", "Year")) }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(trackNo, { trackNo = it.filter(Char::isDigit).take(3) }, label = { Text("Track") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(discNo, { discNo = it.filter(Char::isDigit).take(2) }, label = { Text("Disc") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) scope.launchLibraryMutation {
                    withContext(Dispatchers.IO) {
                        database.trackDao().editMetadata(track.id, title.trim(), artist.trim().ifBlank { null }, albumArtist.trim().ifBlank { null }, genre.trim().ifBlank { null }, year.toIntOrNull(), trackNo.toIntOrNull(), discNo.toIntOrNull())
                    }
                    onDismiss()
                }
            }, enabled = title.isNotBlank()) { Text(tr("Lưu", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Hủy", "Cancel")) } },
    )
}

@Composable
internal fun InfoSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
        }
    }
}

@Composable
internal fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.38f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.62f))
    }
}

@Composable
internal fun SleepTimerDialog(controller: PlaybackController, onDismiss: () -> Unit) {
    val sleep by controller.sleepTimer.collectAsStateWithLifecycle()
    @Composable fun choices(title: String, options: List<Pair<String, () -> Unit>>) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (label, start) ->
                FilledTonalButton({ start(); onDismiss() }, Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text(label, maxLines = 1) }
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Hẹn giờ ngủ", "Sleep timer")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sleepTimerLabel(sleep)?.let { left ->
                    Text(if (sleep.endsAtMs != null) tr("Nhạc dừng sau $left", "Music stops in $left") else tr("Nhạc dừng: $left", "Music stops: $left"), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                }
                FilledTonalButton({ controller.setSleepTimerSongs(1); onDismiss() }, Modifier.fillMaxWidth()) { Text(tr("Hết bài này", "End of this song")) }
                val unit = tr("phút", "min")
                choices(tr("Sau một khoảng thời gian", "After some time"), listOf(15, 30, 45, 60).map { "$it $unit" to { controller.setSleepTimerMinutes(it) } })
                choices(tr("Sau vài bài, kể cả bài này", "After some songs, this one included"), listOf(2, 3, 5, 10).map { "$it" to { controller.setSleepTimerSongs(it) } })
                Text(tr("Hẹn theo thời gian sẽ nhỏ tiếng dần trước khi dừng (không áp dụng với USB Hi-Fi).", "A timed stop fades out first (not with USB Hi-Fi)."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(tr("Đóng", "Close")) } },
        dismissButton = if (sleep.active) { { TextButton({ controller.cancelSleepTimer(); onDismiss() }) { Text(tr("Hủy hẹn giờ", "Cancel timer")) } } } else null,
    )
}
