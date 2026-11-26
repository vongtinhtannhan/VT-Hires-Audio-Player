package hires.vppdangngoan.vthiresaudio.feature.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.work.WorkManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class StorageStats(
    val offlineFiles: Int = 0, val offlineBytes: Long = 0, val temporaryBytes: Long = 0,
    val databaseBytes: Long = 0, val artworkCount: Int = 0, val artworkBytes: Long = 0,
    val lyricsCount: Int = 0, val lyricsBytes: Long = 0, val translations: Int = 0,
    val history: Int = 0, val playlists: Int = 0,
    val smartFiles: Int = 0, val smartBytes: Long = 0,
)

private enum class DeleteGroup { OFFLINE, SMART, TEMPORARY, ARTWORK, LYRICS, TRANSLATIONS, HISTORY, PLAYLISTS, FAVORITES, USER_DATA }

@Composable
fun OfflineCacheScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val db = remember { MusicDatabaseProvider.get(context) }
    val manager = remember { NavidromeDownloadManager(context, hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackCacheFiles::inUse) }
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<DeleteGroup?>(null) }
    var working by remember { mutableStateOf(false) }
    val stats by produceState(StorageStats(), refresh) {
        value = withContext(Dispatchers.IO) {
            val maintenance = db.maintenanceDao()
            val smartDir = File(context.filesDir, SmartCacheWorker.DIRECTORY)
            StorageStats(
                manager.cachedFiles().count { it.extension == "audio" }, manager.cacheSizeBytes(), directorySize(context.cacheDir), databaseSize(context.getDatabasePath("music.db")),
                maintenance.artworkCount(), maintenance.artworkBytes() + ArtworkFileStore.diskBytes(context), maintenance.lyricsCount(), maintenance.lyricsBytes(), maintenance.translationCount(), maintenance.historyCount(), maintenance.playlistCount(),
                smartDir.listFiles()?.count { it.extension == "audio" } ?: 0, directorySize(smartDir),
            )
        }
    }
    fun runStorageTask(action: suspend () -> String) {
        if (working) return
        working = true
        scope.launch {
            try { status = action(); refresh++ }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { status = "Thao tác thất bại: ${error.message}" }
            finally { working = false }
        }
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runStorageTask {
            val backup = UserDataBackup.export(context)
            withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(backup.json) } ?: error("Cannot open backup file") }
            if (backup.lyricsOmitted) "Sao lưu thành công, nhưng không gồm lời bài hát vì dữ liệu quá lớn" else "Sao lưu dữ liệu thành công"
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runStorageTask {
            val json = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { readBackupText(it) } ?: error("Cannot read backup file") }
            val result = UserDataBackup.restore(context, json)
            "Phục hồi: ${result.favorites} yêu thích, ${result.playlists} playlist, ${result.history} lịch sử, ${result.lyrics} lyric, ${result.translations} bản dịch" + if (result.missingTracks > 0) " · bỏ qua ${result.missingTracks} bài không có trong thư viện" else ""
        }
    }

    val offlineTracks by produceState(emptyList<NavidromeDownloadManager.CachedTrack>(), refresh) {
        value = withContext(Dispatchers.IO) { manager.cachedTracks() }
    }
    deleting?.let { group ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Xác nhận xóa") }, text = { Text(deleteDescription(group)) },
            confirmButton = { Button(onClick = {
                deleting = null
                scope.launch {
                    working = true
                    try {
                        withContext(Dispatchers.IO) { clearGroup(group, context, manager) }
                        refresh++; status = "Đã xóa dữ liệu đã chọn"
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { status = "Không thể xóa hết dữ liệu: ${error.message}"; refresh++ }
                    finally { working = false }
                }
            }) { Text("Xóa") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("Hủy") } })
    }

    LazyColumn(modifier.fillMaxSize().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Quản lý dữ liệu & bộ nhớ", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Không thao tác lên file nhạc gốc trong bộ nhớ/USB.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary)

        Section("Tổng quan") {
            StorageRow("Nhạc tải Offline", "${stats.offlineFiles} bài", stats.offlineBytes) { if (!working) deleting = DeleteGroup.OFFLINE }
            StorageRow("Smart Cache", "${stats.smartFiles} bài tự động", stats.smartBytes) { if (!working) deleting = DeleteGroup.SMART }
            StorageRow("Cover trong thư viện", "${stats.artworkCount} ảnh", stats.artworkBytes) { if (!working) deleting = DeleteGroup.ARTWORK }
            StorageRow("Lyric đã lưu", "${stats.lyricsCount} lyric", stats.lyricsBytes) { if (!working) deleting = DeleteGroup.LYRICS }
            StorageRow("Bản dịch lyric", "${stats.translations} bản dịch", null) { if (!working) deleting = DeleteGroup.TRANSLATIONS }
            StorageRow("Cache tạm", "Ảnh và dữ liệu tạm", stats.temporaryBytes) { if (!working) deleting = DeleteGroup.TEMPORARY }
            StorageRow("Cơ sở dữ liệu", "Room + WAL", stats.databaseBytes, null)
        }

        Section("Dữ liệu người dùng") {
            StorageRow("Lịch sử nghe", "${stats.history} lượt", null) { if (!working) deleting = DeleteGroup.HISTORY }
            StorageRow("Playlist", "${stats.playlists} playlist", null) { if (!working) deleting = DeleteGroup.PLAYLISTS }
            StorageRow("Yêu thích", "Bỏ toàn bộ đánh dấu", null) { if (!working) deleting = DeleteGroup.FAVORITES }
        }

        Section("Sao lưu & phục hồi") {
            Text("Sao lưu cài đặt, yêu thích, playlist, lịch sử, lyric và bản dịch. Mật khẩu và file nhạc Offline không được đưa vào bản sao lưu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { backupLauncher.launch("vt-hires-backup.json") }, enabled = !working, modifier = Modifier.fillMaxWidth()) { Text("Sao lưu ra tệp") }
            OutlinedButton(onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain")) }, enabled = !working, modifier = Modifier.fillMaxWidth()) { Text("Phục hồi từ tệp") }
        }

        }
        }
        if (offlineTracks.isNotEmpty()) {
            item { Text("Bài hát Offline", style = MaterialTheme.typography.titleMedium) }
            items(offlineTracks, key = { it.cacheKey }) { track ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(track.title, maxLines = 1); Text(track.artist.orEmpty(), style = MaterialTheme.typography.bodySmall) }
                    TextButton(enabled = !working, onClick = {
                        scope.launch {
                            working = true
                            try {
                                withContext(Dispatchers.IO) { check(manager.deleteCachedTrack(track)) { "Bài đang phát hoặc không xoá được file" } }
                                refresh++
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (error: Exception) { status = "Xóa thất bại: ${error.message}" }
                            finally { working = false }
                        }
                    }) { Text("Xóa") }
                }
            }
        }
        item {
        Column {
        Button(onClick = { if (!working) deleting = DeleteGroup.USER_DATA }, enabled = !working, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error), modifier = Modifier.fillMaxWidth()) { Text("Xóa toàn bộ cache và dữ liệu người dùng") }
        Spacer(Modifier.height(24.dp))
        }
        }
    }
}

@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content) }
}

@Composable private fun StorageRow(title: String, subtitle: String, bytes: Long?, onDelete: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().then(if (onDelete != null) Modifier.clickable(onClick = onDelete) else Modifier).padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        bytes?.let { Text(formatBytes(it), fontWeight = FontWeight.SemiBold) }
        if (onDelete != null) Text("  Xóa", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
    }
}

internal suspend fun readBackupText(reader: java.io.Reader): String {
    val result = StringBuilder()
    val buffer = CharArray(16 * 1024)
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = reader.read(buffer)
        if (count < 0) break
        require(result.length.toLong() + count <= 16L * 1024 * 1024) { "Backup is too large (maximum 16 million characters)" }
        result.append(buffer, 0, count)
    }
    return result.toString()
}

private suspend fun clearGroup(group: DeleteGroup, context: android.content.Context, manager: NavidromeDownloadManager) {
    // Stop producers before waiting for the mutation barrier. All app workers
    // enter this gate; cancellation is drained before destructive changes begin.
    WorkManager.getInstance(context).cancelAllWork().result.get()
    LibraryMutationGate.maintain {
        val db = MusicDatabaseProvider.get(context)
        val maintenance = db.maintenanceDao()
        db.withTransaction {
            when (group) {
                DeleteGroup.ARTWORK -> { maintenance.unlinkArtwork(); maintenance.clearArtwork() }
                DeleteGroup.LYRICS -> { maintenance.unlinkLyrics(); maintenance.clearLyrics() }
                DeleteGroup.TRANSLATIONS -> maintenance.clearTranslations()
                DeleteGroup.HISTORY -> maintenance.clearHistory()
                DeleteGroup.PLAYLISTS -> { maintenance.clearPlaylistTracks(); maintenance.clearPlaylists() }
                DeleteGroup.FAVORITES -> maintenance.clearFavorites()
                DeleteGroup.USER_DATA -> {
                    maintenance.clearHistory(); maintenance.clearFavorites(); maintenance.clearPlaylistTracks()
                    maintenance.clearPlaylists(); maintenance.clearTranslations(); maintenance.unlinkLyrics()
                    maintenance.clearLyrics(); maintenance.unlinkArtwork(); maintenance.clearArtwork()
                }
                else -> Unit
            }
        }
        // Database commits first. File failures remain visible and can be retried;
        // a database rollback must never leave rows pointing to deleted artwork.
        fun remove(file: File) { check(!file.exists() || file.deleteRecursively()) { "Cannot delete ${file.name}" } }
        when (group) {
            DeleteGroup.OFFLINE -> manager.clearCache()
            DeleteGroup.SMART -> remove(File(context.filesDir, SmartCacheWorker.DIRECTORY))
            DeleteGroup.TEMPORARY -> context.cacheDir.listFiles()?.forEach(::remove)
            DeleteGroup.ARTWORK -> ArtworkFileStore.clearFiles(context)
            DeleteGroup.USER_DATA -> {
                manager.clearCache(); remove(File(context.filesDir, SmartCacheWorker.DIRECTORY))
                context.cacheDir.listFiles()?.forEach(::remove)
                remove(File(context.filesDir, "smb-playback")); remove(File(context.filesDir, "webdav-playback"))
                ArtworkFileStore.clearFiles(context)
            }
            else -> Unit
        }
    }
}

private fun deleteDescription(group: DeleteGroup) = when (group) {
    DeleteGroup.OFFLINE -> "Xóa toàn bộ nhạc Navidrome đã tải Offline?"
    DeleteGroup.SMART -> "Xóa toàn bộ bài hát Smart Cache? Ứng dụng sẽ tải lại khi tính năng đang bật."
    DeleteGroup.TEMPORARY -> "Xóa cache tạm? Ứng dụng sẽ tạo lại khi cần."
    DeleteGroup.ARTWORK -> "Xóa toàn bộ cover đã lưu? Không xóa file nhạc gốc."
    DeleteGroup.LYRICS -> "Xóa toàn bộ lyric đã lưu?"
    DeleteGroup.TRANSLATIONS -> "Xóa toàn bộ bản dịch lyric?"
    DeleteGroup.HISTORY -> "Xóa toàn bộ lịch sử nghe?"
    DeleteGroup.PLAYLISTS -> "Xóa toàn bộ playlist người dùng?"
    DeleteGroup.FAVORITES -> "Bỏ yêu thích tất cả bài hát?"
    DeleteGroup.USER_DATA -> "Xóa toàn bộ cache, cover, lyric, bản dịch, lịch sử, playlist và yêu thích? Thư viện và file nhạc gốc vẫn được giữ lại."
}

private fun directorySize(file: File): Long = if (!file.exists()) 0 else if (file.isFile) file.length() else file.listFiles()?.sumOf(::directorySize) ?: 0
private fun databaseSize(file: File): Long = listOf(file, File(file.path + "-wal"), File(file.path + "-shm")).filter { it.exists() }.sumOf { it.length() }
private fun formatBytes(bytes: Long): String = when { bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024)); bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024)); bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0); else -> "$bytes B" }
