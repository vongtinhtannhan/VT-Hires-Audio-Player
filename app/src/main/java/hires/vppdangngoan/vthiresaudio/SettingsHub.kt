package hires.vppdangngoan.vthiresaudio
import hires.vppdangngoan.vthiresaudio.core.common.ThemeMode
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import hires.vppdangngoan.vthiresaudio.ui.theme.neumorphism


import android.os.Bundle

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.hilt.navigation.compose.hiltViewModel
import hires.vppdangngoan.vthiresaudio.MainViewModel
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.navArgument
import androidx.navigation.NavType
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.feature.library.playbackUri
import hires.vppdangngoan.vthiresaudio.feature.library.buildPlaybackQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavHostController
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler
import hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import android.net.Uri
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.provider.DocumentsContract
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import hires.vppdangngoan.vthiresaudio.ui.theme.VTHiresAudioPlayerTheme
import hires.vppdangngoan.vthiresaudio.ui.theme.neumorphism
import hires.vppdangngoan.vthiresaudio.feature.home.HomeScreen
import hires.vppdangngoan.vthiresaudio.feature.library.LibraryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.HistoryScreen
import hires.vppdangngoan.vthiresaudio.feature.library.FavoritesScreen
import hires.vppdangngoan.vthiresaudio.feature.library.StatisticsScreen
import hires.vppdangngoan.vthiresaudio.feature.player.NowPlayingScreen
import hires.vppdangngoan.vthiresaudio.feature.player.MiniPlayer
import hires.vppdangngoan.vthiresaudio.feature.player.QueueScreen
import hires.vppdangngoan.vthiresaudio.feature.player.LyricsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.AudioOutputScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSettingsScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.OfflineCacheScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourcesScreen
import hires.vppdangngoan.vthiresaudio.feature.settings.RemoteSourceScanWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.SmartCacheWorker
import hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl

import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject


data class NavDestination(val path: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

enum class SettingsHubSection { LIBRARY, LYRICS, TASKS }

/**
 * Settings pages that need the shared library/worker state: local folders, lyrics and
 * background tasks. Each section renders as its own page; nothing is stacked any more.
 */
@Composable
fun SettingsHubScreen(
    vietnamese: Boolean,
    section: SettingsHubSection,
    onOpenDuplicates: () -> Unit = {},
    viewModel: MainViewModel = hiltViewModel()
) {
    val vi = vietnamese
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val sourceDao = viewModel.musicSourceDao
    val sources by sourceDao.observeAll().collectAsState(emptyList())
    val localSources = sources.filter { it.type.equals("local", ignoreCase = true) }
    val remoteSources = sources.filter { it.type.equals("smb", true) || it.type.equals("webdav", true) }

    val lyricsPrefs = androidx.compose.runtime.remember { context.getSharedPreferences("lyrics_preferences", android.content.Context.MODE_PRIVATE) }
    val appPrefs = androidx.compose.runtime.remember { context.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE) }

    var translationEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(lyricsPrefs.getBoolean("show_translation", true)) }
    var translationLanguage by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(lyricsPrefs.getString("language", "vi") ?: "vi") }
    var choosingLanguage by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var skipShortSounds by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(appPrefs.getBoolean(hires.vppdangngoan.vthiresaudio.source.local.SKIP_SHORT_SOUNDS_KEY, true)) }
    var performanceMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(appPrefs.getString("scan_performance", "slow") ?: "slow") }

    val workManager = androidx.compose.runtime.remember { androidx.work.WorkManager.getInstance(context) }
    var pendingLocalRemoval by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity?>(null) }
    val lyricDownloadWork by androidx.compose.runtime.remember { workManager.getWorkInfosForUniqueWorkFlow(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_DOWNLOAD) }.collectAsState(emptyList())
    val lyricTranslationWork by androidx.compose.runtime.remember { workManager.getWorkInfosForUniqueWorkFlow(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_TRANSLATE) }.collectAsState(emptyList())
    val navidromeSyncWork by androidx.compose.runtime.remember { workManager.getWorkInfosForUniqueWorkFlow(hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker.UNIQUE_WORK) }.collectAsState(emptyList())

    val downloadInfo = lyricDownloadWork.firstOrNull()
    val translationInfo = lyricTranslationWork.firstOrNull()

    fun enqueueLyricsWork(mode: String, forceTranslation: Boolean = false) {
        val name = if (mode == hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_DOWNLOAD) hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_DOWNLOAD else hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_TRANSLATE
        hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl.setPaused(context, if (mode == hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_DOWNLOAD) hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl.LYRICS_DOWNLOAD else hires.vppdangngoan.vthiresaudio.feature.settings.TaskControl.LYRICS_TRANSLATE, false)
        val request = androidx.work.OneTimeWorkRequestBuilder<hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker>()
            .setInputData(androidx.work.workDataOf(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_MODE to mode, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_LANGUAGE to translationLanguage, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_FORCE to forceTranslation))
            // Translation works offline once its model is on the device, so only the download waits for a network.
            .apply { if (mode == hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_DOWNLOAD) hires.vppdangngoan.vthiresaudio.source.navidrome.waitForNetwork(this) }
            .build()
        workManager.enqueueUniqueWork(name, androidx.work.ExistingWorkPolicy.REPLACE, request)
        android.widget.Toast.makeText(context, if (mode == hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_DOWNLOAD) (if (vi) "Đã đưa tác vụ vào hàng đợi. Nếu chưa có mạng, tác vụ sẽ chờ kết nối." else "Task queued. It will wait until a network connection is available.")
            else (if (vi) "Đã đưa tác vụ dịch vào hàng đợi. Lần đầu cần mạng để tải gói ngôn ngữ." else "Translation queued. The first run needs a network to download the language pack."), android.widget.Toast.LENGTH_LONG).show()
    }

    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Only read access is needed. Some providers grant no write access, and asking for both
            // in one call then keeps neither.
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                .onFailure { android.widget.Toast.makeText(context, if (vi) "Không giữ được quyền đọc thư mục này" else "Could not keep read access to this folder", android.widget.Toast.LENGTH_LONG).show() }
            hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.rememberTree(context, uri)
            scope.launch {
                val draft = hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity(name = (uri.lastPathSegment ?: uri.toString()), type = "local", rootUri = uri.toString())
                sourceDao.findByUri(draft.rootUri)?.id ?: sourceDao.upsert(draft)
            }
        }
    }

    fun fallbackScanWholeStorage() {
        scope.launch {
            val rootUri = "mediastore://external/audio"
            val draft = hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity(name = if (vi) "Toàn bộ bộ nhớ / USB" else "All storage / USB", type = "local", rootUri = rootUri)
            val id = sourceDao.findByUri(rootUri)?.id ?: sourceDao.upsert(draft)
            val entity = sourceDao.findByUri(rootUri) ?: draft.copy(id = id)
            hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.schedule(context, entity)
        }
        android.widget.Toast.makeText(context, if (vi) "Đang quét nhạc trong bộ nhớ máy và USB." else "Scanning device and USB music.", android.widget.Toast.LENGTH_LONG).show()
    }

    var pendingUri by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<android.net.Uri?>(null) }
    var pendingWholeStorage by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var launchPickerSafe: ((android.net.Uri?) -> Unit)? = null

    val requestAudioPermission = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (pendingWholeStorage) fallbackScanWholeStorage() else launchPickerSafe?.invoke(pendingUri)
        } else {
            android.widget.Toast.makeText(context, if (vi) "Cần quyền Âm thanh và nhạc để quét thư viện." else "Music and audio permission is required to scan the library.", android.widget.Toast.LENGTH_LONG).show()
        }
        pendingWholeStorage = false
    }

    launchPickerSafe = { uri: android.net.Uri? ->
        try {
            picker.launch(uri)
        } catch (e: android.content.ActivityNotFoundException) {
            val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
            if (android.os.Build.VERSION.SDK_INT < 23 || androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                fallbackScanWholeStorage()
            } else {
                pendingUri = uri
                requestAudioPermission.launch(permission)
            }
        }
    }

    fun scanWholeStorage() {
        val permission = if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE
        if (android.os.Build.VERSION.SDK_INT < 23 || androidx.core.content.ContextCompat.checkSelfPermission(context, permission) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            fallbackScanWholeStorage()
        } else {
            pendingUri = null
            pendingWholeStorage = true
            requestAudioPermission.launch(permission)
        }
    }

    fun rescanLocal(message: String) {
        localSources.forEach { source ->
            context.getSharedPreferences(hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker.PREFS, android.content.Context.MODE_PRIVATE).edit().putBoolean("paused_${source.id}", false).apply()
            hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.schedule(context, source)
        }
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    val lyricProgress: (androidx.work.WorkInfo) -> String = { info ->
        val p = info.progress
        "${p.getInt(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_DONE, 0)}/${p.getInt(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_TOTAL, 0)} · " +
            (if (vi) "thành công " else "ok ") + p.getInt(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_SUCCESS, 0) + " · " +
            (if (vi) "lỗi " else "failed ") + p.getInt(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.KEY_FAILED, 0)
    }

    when (section) {
        SettingsHubSection.LIBRARY -> SettingsPage(
            overline = if (vi) "THƯ VIỆN" else "LIBRARY",
            title = if (vi) "Thư mục trên máy" else "Local folders",
            subtitle = if (vi) "Chọn nơi ứng dụng tìm nhạc trên thiết bị" else "Choose where the app looks for music on this device",
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button({ launchPickerSafe?.invoke(hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.rememberedTree(context)) }, Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Outlined.FolderOpen, null); Text(if (vi) "Thêm thư mục" else "Add folder", Modifier.padding(start = 6.dp), maxLines = 1)
                }
                androidx.compose.material3.FilledTonalButton({ scanWholeStorage() }, Modifier.weight(1f).height(48.dp)) {
                    Icon(Icons.Outlined.Search, null); Text(if (vi) "Quét bộ nhớ" else "Scan storage", Modifier.padding(start = 6.dp), maxLines = 1)
                }
            }

            Text(if (vi) "Để đọc file LRC và ảnh bìa đặt cạnh nhạc, dùng Thêm thư mục và cấp quyền cho thư mục đó." else "To read LRC files and covers beside your music, add the folder and grant folder access.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SettingsSectionLabel(if (vi) "Thư mục đã thêm" else "Added folders")
            SettingsGroup {
                if (localSources.isEmpty()) {
                    SettingsBlock { Text(if (vi) "Chưa có thư mục nào. Thêm thư mục hoặc quét toàn bộ bộ nhớ." else "No folders yet. Add a folder or scan all storage.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                localSources.forEachIndexed { index, source ->
                    if (index > 0) SettingsDivider()
                    val sourceUri = android.net.Uri.parse(source.rootUri)
                    val permissionMissing = !hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.hasReadPermission(context, sourceUri)
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        SettingsIconTile(Icons.Outlined.FolderOpen, if (permissionMissing) MaterialTheme.colorScheme.error else SettingsAccents.Teal)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(source.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            if (permissionMissing) Text(if (vi) "Mất quyền truy cập — thêm lại thư mục để cấp quyền" else "Access lost — add the folder again to grant access", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.IconButton(onClick = { pendingLocalRemoval = source }) { Icon(Icons.Outlined.DeleteOutline, if (vi) "Xoá thư mục" else "Remove folder", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }

            pendingLocalRemoval?.let { source ->
                val trackCount by androidx.compose.runtime.remember(source.id) { sourceDao.observeTrackCount(source.id) }.collectAsState(0)
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { pendingLocalRemoval = null },
                    title = { Text(if (vi) "Gỡ thư mục ${source.name}?" else "Remove folder ${source.name}?") },
                    text = { Text(if (vi) "$trackCount bài sẽ bị gỡ khỏi thư viện, cùng lịch sử nghe, yêu thích và vị trí trong playlist của chúng. File trên máy không bị xoá." else "$trackCount songs will be removed from the library, with their listening history, favourites and playlist entries. Files on the device are not deleted.") },
                    confirmButton = {
                        Button(onClick = {
                            pendingLocalRemoval = null
                            removeLocalSource(context, workManager, sourceDao, source)
                        }, colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text(if (vi) "Gỡ thư mục" else "Remove") }
                    },
                    dismissButton = { androidx.compose.material3.OutlinedButton(onClick = { pendingLocalRemoval = null }) { Text(if (vi) "Huỷ" else "Cancel") } },
                )
            }

            SettingsSectionLabel(if (vi) "Bảo trì" else "Maintenance")
            SettingsGroup {
                SettingsNavRow(
                    if (vi) "Cập nhật thư viện" else "Update library",
                    if (vi) "Quét lại mọi thư mục để tìm bài mới" else "Rescan every folder for new tracks",
                    Icons.Outlined.Refresh, SettingsAccents.Cyan,
                ) { if (localSources.isNotEmpty()) rescanLocal(if (vi) "Đã bắt đầu cập nhật thư viện." else "Library update started.") }
                SettingsDivider()
                SettingsSwitchRow(
                    if (vi) "Bỏ qua nhạc chuông và file ngắn" else "Leave out ringtones and short files",
                    if (vi) "\"Quét bộ nhớ\" ẩn nhạc chuông, ghi âm, podcast và file dưới 30 giây. Áp dụng từ lần quét sau; không xoá file." else "\"Scan storage\" hides ringtones, recordings, podcasts and files under 30 seconds. Applies from the next scan; no file is deleted.",
                    skipShortSounds,
                ) { skipShortSounds = it; appPrefs.edit().putBoolean(hires.vppdangngoan.vthiresaudio.source.local.SKIP_SHORT_SOUNDS_KEY, it).apply() }
                SettingsDivider()
                SettingsNavRow(
                    if (vi) "Tìm cover còn thiếu" else "Find missing covers",
                    if (vi) "Tìm và cập nhật ảnh bìa cho bài chưa có" else "Find and update artwork for tracks without it",
                    Icons.Outlined.Search, SettingsAccents.Gold,
                ) { if (localSources.isNotEmpty()) rescanLocal(if (vi) "Đang tìm và cập nhật cover thiếu." else "Finding and updating missing covers.") }
                SettingsDivider()
                SettingsNavRow(
                    if (vi) "Bài trùng" else "Duplicate songs",
                    if (vi) "Tìm bài lưu nhiều lần và ẩn bản kém hơn" else "Find songs stored more than once and hide the weaker copies",
                    androidx.compose.material.icons.Icons.Outlined.ContentCopy, SettingsAccents.Violet,
                ) { onOpenDuplicates() }
            }
        }

        SettingsHubSection.LYRICS -> SettingsPage(
            overline = "LYRICS",
            title = if (vi) "Lời bài hát" else "Lyrics",
            subtitle = if (vi) "Hiển thị bản dịch và xử lý hàng loạt cho cả thư viện" else "Translation display and bulk processing for the whole library",
        ) {
            LyricsFontSettings(vi)
            FloatingLyricsSettings(vi)
            LyricsProviderSettings(vi)

            SettingsSectionLabel(if (vi) "Bản dịch" else "Translation")
            SettingsGroup {
                SettingsSwitchRow(
                    if (vi) "Hiển thị bản dịch" else "Show translation",
                    if (vi) "Hiện dòng dịch dưới lời gốc khi phát" else "Show the translated line under the original while playing",
                    translationEnabled,
                ) { translationEnabled = it; lyricsPrefs.edit().putBoolean("show_translation", it).apply() }
                SettingsDivider()
                SettingsNavRow(
                    if (vi) "Ngôn ngữ dịch" else "Translation language",
                    translationLanguageName(translationLanguage, vi),
                    androidx.compose.material.icons.Icons.Outlined.Translate, SettingsAccents.Teal,
                ) { if (translationEnabled) choosingLanguage = true }
            }

            if (choosingLanguage) TranslationLanguageDialog(vi, translationLanguage, onDismiss = { choosingLanguage = false }) {
                translationLanguage = it; lyricsPrefs.edit().putString("language", it).apply(); choosingLanguage = false
            }

            SettingsSectionLabel(if (vi) "Xử lý hàng loạt" else "Bulk actions")
            SettingsGroup {
                SettingsBlock {
                    Text(if (vi) "Phần dịch dùng Google Translate service." else "Translation uses the Google Translate service.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    Button({ enqueueLyricsWork(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_DOWNLOAD) }, Modifier.fillMaxWidth().height(48.dp), enabled = downloadInfo?.state != androidx.work.WorkInfo.State.RUNNING) { Text(if (vi) "Tải lyric cho cả thư viện" else "Download lyrics for library", maxLines = 1) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        androidx.compose.material3.FilledTonalButton({ enqueueLyricsWork(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_TRANSLATE, false) }, Modifier.weight(1f), enabled = translationEnabled && translationInfo?.state != androidx.work.WorkInfo.State.RUNNING) { Text(if (vi) "Dịch bài chưa dịch" else "Translate missing", maxLines = 1) }
                        OutlinedButton({ enqueueLyricsWork(hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.MODE_TRANSLATE, true) }, Modifier.weight(1f), enabled = translationEnabled && translationInfo?.state != androidx.work.WorkInfo.State.RUNNING) { Text(if (vi) "Dịch lại tất cả" else "Retranslate all", maxLines = 1) }
                    }
                }
                SettingsDivider()
                TaskStatusRow(vi, downloadInfo, if (vi) "Tải lyric" else "Lyric download", TaskControl.LYRICS_DOWNLOAD, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_DOWNLOAD, workManager, lyricProgress)
                SettingsDivider()
                TaskStatusRow(vi, translationInfo, if (vi) "Dịch lyric" else "Lyric translation", TaskControl.LYRICS_TRANSLATE, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_TRANSLATE, workManager, lyricProgress)
            }
        }

        SettingsHubSection.TASKS -> SettingsPage(
            overline = if (vi) "HỆ THỐNG" else "SYSTEM",
            title = if (vi) "Tác vụ nền" else "Background tasks",
            subtitle = if (vi) "Theo dõi, tạm dừng hoặc dừng các tác vụ đang chạy" else "Monitor, pause or stop running work",
        ) {
            SettingsSectionLabel(if (vi) "Lyric & đồng bộ" else "Lyrics & sync")
            SettingsGroup {
                TaskStatusRow(vi, downloadInfo, if (vi) "Tải lyric" else "Lyric download", TaskControl.LYRICS_DOWNLOAD, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_DOWNLOAD, workManager, lyricProgress)
                SettingsDivider()
                TaskStatusRow(vi, translationInfo, if (vi) "Dịch lyric" else "Lyric translation", TaskControl.LYRICS_TRANSLATE, hires.vppdangngoan.vthiresaudio.LyricsMaintenanceWorker.UNIQUE_TRANSLATE, workManager, lyricProgress)
                SettingsDivider()
                TaskStatusRow(vi, navidromeSyncWork.firstOrNull(), if (vi) "Đồng bộ Navidrome" else "Navidrome sync", TaskControl.NAVIDROME, hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker.UNIQUE_WORK, workManager) { info ->
                    "Album ${info.progress.getInt(hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker.KEY_ALBUM_INDEX, 0)}/${info.progress.getInt(hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker.KEY_TOTAL_ALBUMS, 0)} · " +
                        (if (vi) "bài hát " else "tracks ") + info.progress.getInt(hires.vppdangngoan.vthiresaudio.feature.settings.NavidromeSyncWorker.KEY_IMPORTED, 0)
                }
            }

            if (localSources.isNotEmpty() || remoteSources.isNotEmpty()) {
                SettingsSectionLabel(if (vi) "Quét thư viện" else "Library scans")
                SettingsGroup {
                    localSources.forEachIndexed { index, source ->
                        if (index > 0) SettingsDivider()
                        val works by androidx.compose.runtime.remember(source.id) { workManager.getWorkInfosForUniqueWorkFlow("local-scan-${source.id}") }.collectAsState(emptyList())
                        val info = works.firstOrNull()
                        val data = if (info?.state?.isFinished == true) info.outputData else info?.progress
                        ScanStatusRow(
                            vi = vi,
                            title = source.name,
                            state = info?.state,
                            detail = data?.let {
                                val current = it.getString(hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker.KEY_CURRENT_FILE).orEmpty()
                                (if (vi) "Đã quét " else "Scanned ") + it.getInt(hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker.KEY_SCANNED, 0) +
                                    (if (vi) " · cập nhật " else " · updated ") + it.getInt(hires.vppdangngoan.vthiresaudio.source.local.LocalScanWorker.KEY_IMPORTED, 0) +
                                    (if (current.isNotBlank()) " · $current" else "")
                            },
                            progress = null,
                            errorText = null,
                        ) { workManager.cancelUniqueWork("local-scan-${source.id}") }
                    }
                    remoteSources.forEachIndexed { index, source ->
                        if (index > 0 || localSources.isNotEmpty()) SettingsDivider()
                        val works by androidx.compose.runtime.remember(source.id) { workManager.getWorkInfosForUniqueWorkFlow(RemoteSourceScanWorker.uniqueName(source.id)) }.collectAsState(emptyList())
                        val info = works.firstOrNull()
                        val data = if (info?.state?.isFinished == true) info.outputData else info?.progress
                        val scanned = data?.getInt(RemoteSourceScanWorker.KEY_SCANNED, 0) ?: 0
                        val total = data?.getInt(RemoteSourceScanWorker.KEY_TOTAL, 0) ?: 0
                        ScanStatusRow(
                            vi = vi,
                            title = "${source.type.uppercase()} · ${source.name}",
                            state = info?.state,
                            detail = data?.let {
                                val current = it.getString(RemoteSourceScanWorker.KEY_CURRENT).orEmpty()
                                (if (vi) "Đã quét " else "Scanned ") + "$scanned/$total" +
                                    (if (vi) " · mới " else " · new ") + it.getInt(RemoteSourceScanWorker.KEY_IMPORTED, 0) +
                                    (if (vi) " · bỏ qua " else " · skipped ") + it.getInt(RemoteSourceScanWorker.KEY_SKIPPED, 0) +
                                    (if (current.isNotBlank()) " · $current" else "")
                            },
                            progress = if (total > 0) scanned.toFloat() / total else null,
                            errorText = info?.outputData?.getString(RemoteSourceScanWorker.KEY_ERROR),
                        ) { workManager.cancelUniqueWork(RemoteSourceScanWorker.uniqueName(source.id)) }
                    }
                }
            }

            SettingsSectionLabel(if (vi) "Hiệu năng" else "Performance")
            SettingsGroup {
                SettingsBlock {
                    SettingsSegmented(listOf("slow" to (if (vi) "An toàn" else "Safe"), "turbo" to (if (vi) "Siêu tốc" else "Turbo")), performanceMode) {
                        performanceMode = it; appPrefs.edit().putString("scan_performance", it).apply()
                    }
                    Text(
                        if (performanceMode == "slow") (if (vi) "Chạy lần lượt, ít tốn pin và ổn định nhất." else "Runs sequentially; lowest battery use and most stable.")
                        else (if (vi) "Tăng số luồng xử lý để quét và tải nhanh hơn." else "Uses more parallel workers for faster scans and downloads."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun isActive(state: androidx.work.WorkInfo.State?) =
    state == androidx.work.WorkInfo.State.RUNNING || state == androidx.work.WorkInfo.State.ENQUEUED || state == androidx.work.WorkInfo.State.BLOCKED

@Composable
private fun taskStateLabel(vi: Boolean, state: androidx.work.WorkInfo.State?, paused: Boolean = false): Pair<String, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (state) {
        androidx.work.WorkInfo.State.RUNNING -> if (paused) (if (vi) "Tạm dừng" else "Paused") to SettingsAccents.Gold else (if (vi) "Đang chạy" else "Running") to scheme.primary
        androidx.work.WorkInfo.State.ENQUEUED, androidx.work.WorkInfo.State.BLOCKED -> (if (vi) "Đang chờ" else "Waiting") to SettingsAccents.Gold
        androidx.work.WorkInfo.State.FAILED -> (if (vi) "Thất bại" else "Failed") to scheme.error
        androidx.work.WorkInfo.State.SUCCEEDED -> (if (vi) "Hoàn tất" else "Done") to SettingsAccents.Teal
        androidx.work.WorkInfo.State.CANCELLED -> (if (vi) "Đã dừng" else "Stopped") to scheme.onSurfaceVariant
        null -> (if (vi) "Không chạy" else "Idle") to scheme.onSurfaceVariant
    }
}

@Composable
private fun StateChip(label: String, color: Color) {
    Text(
        label,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(color.copy(alpha = .14f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** One pausable/stoppable WorkManager job with its state chip and progress line. */
@Composable
private fun TaskStatusRow(
    vi: Boolean,
    info: androidx.work.WorkInfo?,
    label: String,
    controlKey: String,
    uniqueName: String,
    workManager: androidx.work.WorkManager,
    progressText: (androidx.work.WorkInfo) -> String,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val paused = androidx.compose.runtime.remember(info?.id, controlKey) { androidx.compose.runtime.mutableStateOf(TaskControl.isPaused(context, controlKey)) }
    val active = isActive(info?.state)
    val (stateText, stateColor) = taskStateLabel(vi, info?.state, paused.value)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                StateChip(stateText, stateColor)
            }
            if (info != null && active) Text(progressText(info), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info?.state == androidx.work.WorkInfo.State.FAILED) Text(info.outputData.getString("error") ?: (if (vi) "Kiểm tra cấu hình" else "Check configuration"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (info?.state == androidx.work.WorkInfo.State.RUNNING && !paused.value) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(50)))
        }
        if (active) {
            androidx.compose.material3.IconButton(onClick = {
                paused.value = !paused.value
                TaskControl.setPaused(context, controlKey, paused.value)
            }) { Icon(if (paused.value) Icons.Outlined.PlayArrow else Icons.Outlined.Pause, if (paused.value) (if (vi) "Tiếp tục" else "Resume") else (if (vi) "Tạm dừng" else "Pause")) }
            androidx.compose.material3.IconButton(onClick = {
                TaskControl.setPaused(context, controlKey, false)
                workManager.cancelUniqueWork(uniqueName)
            }) { Icon(Icons.Outlined.Stop, if (vi) "Dừng" else "Stop") }
        }
    }
}

/** A library scan (local or remote) with optional determinate progress. */
@Composable
private fun ScanStatusRow(
    vi: Boolean,
    title: String,
    state: androidx.work.WorkInfo.State?,
    detail: String?,
    progress: Float?,
    errorText: String?,
    onStop: () -> Unit,
) {
    val active = state == androidx.work.WorkInfo.State.RUNNING || state == androidx.work.WorkInfo.State.ENQUEUED
    val (stateText, stateColor) = taskStateLabel(vi, state)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                StateChip(stateText, stateColor)
            }
            if (active && detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (state == androidx.work.WorkInfo.State.FAILED && !errorText.isNullOrBlank()) Text(errorText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
            if (active) {
                val barModifier = Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(50))
                if (progress != null) androidx.compose.material3.LinearProgressIndicator(progress = { progress }, modifier = barModifier) else androidx.compose.material3.LinearProgressIndicator(barModifier)
            }
        }
        if (active) androidx.compose.material3.IconButton(onClick = onStop) { Icon(Icons.Outlined.Stop, if (vi) "Dừng quét" else "Stop scan") }
    }
}

/** Equalizer and playback-pipeline options (moved out of the old "Appearance & App" block). */
@Composable
fun PlaybackSettingsScreen(vietnamese: Boolean) {
    val vi = vietnamese
    val context = androidx.compose.ui.platform.LocalContext.current
    val playerPrefs = androidx.compose.runtime.remember { context.getSharedPreferences("player_prefs", android.content.Context.MODE_PRIVATE) }
    var equalizerEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getBoolean("equalizer_enabled", false)) }
    var equalizerPreset by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getString("equalizer_preset", "flat") ?: "flat") }
    var eqGains by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(hires.vppdangngoan.vthiresaudio.playback.mediaservice.EqualizerPresets.gainsFor(equalizerPreset, playerPrefs.getString(hires.vppdangngoan.vthiresaudio.playback.mediaservice.EqualizerPresets.KEY_GAINS, null))) }
    var replayGainMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getString(hires.vppdangngoan.vthiresaudio.playback.mediaservice.ReplayGainSettings.KEY_MODE, "off") ?: "off") }
    var replayGainUntagged by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getInt(hires.vppdangngoan.vthiresaudio.playback.mediaservice.ReplayGainSettings.KEY_UNTAGGED_DB, 0)) }
    var silenceSkippingEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getBoolean("silence_skipping_enabled", false)) }
    var usbHiFiEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false)) }
    var usbStrictEnabled by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)) }
    var navidromeDataSaver by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(playerPrefs.getBoolean(hires.vppdangngoan.vthiresaudio.playback.mediaservice.NavidromeStreamingSettings.KEY_DATA_SAVER, false)) }
    androidx.compose.runtime.DisposableEffect(playerPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == UsbAudioPolicy.KEY_HIFI) usbHiFiEnabled = playerPrefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false)
            if (key == UsbAudioPolicy.KEY_STRICT) usbStrictEnabled = playerPrefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)
            if (key == hires.vppdangngoan.vthiresaudio.playback.mediaservice.NavidromeStreamingSettings.KEY_DATA_SAVER) navidromeDataSaver = playerPrefs.getBoolean(key, false)
        }
        playerPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { playerPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    SettingsPage(
        overline = if (vi) "ÂM THANH" else "AUDIO",
        title = if (vi) "Phát nhạc" else "Playback",
        subtitle = if (vi) "Xử lý âm thanh khi phát" else "Audio processing during playback",
    ) {
        SettingsSectionLabel("Equalizer")
        SettingsGroup {
            SettingsSwitchRow(
                "Equalizer",
                if (usbHiFiEnabled) (if (vi) "Tạm tắt vì USB Hi-Fi đang bật để giữ nguyên tín hiệu" else "Disabled while USB Hi-Fi keeps the signal untouched")
                else (if (vi) "Chỉnh âm sắc theo preset" else "Shape the tone with a preset"),
                checked = !usbHiFiEnabled && equalizerEnabled,
                enabled = !usbHiFiEnabled,
            ) { equalizerEnabled = it; playerPrefs.edit().putBoolean("equalizer_enabled", it).apply() }
            SettingsDivider()
            SettingsBlock {
                Text("Preset", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsSegmented(
                    listOf("flat" to "Flat", "bass" to "Bass", "vocal" to "Vocal", "treble" to "Treble", "custom" to (if (vi) "Tùy chỉnh" else "Custom")),
                    equalizerPreset, enabled = !usbHiFiEnabled && equalizerEnabled,
                ) { preset ->
                    val presets = hires.vppdangngoan.vthiresaudio.playback.mediaservice.EqualizerPresets
                    equalizerPreset = preset
                    if (preset == presets.CUSTOM) playerPrefs.edit().putString(presets.KEY_PRESET, preset).putString(presets.KEY_GAINS, presets.serialize(eqGains)).apply()
                    else { eqGains = presets.gainsFor(preset, null); playerPrefs.edit().putString(presets.KEY_PRESET, preset).apply() }
                }
            }
            SettingsDivider()
            SettingsBlock {
                val presets = hires.vppdangngoan.vthiresaudio.playback.mediaservice.EqualizerPresets
                Text(
                    if (vi) "Kéo từng băng tần để tự chỉnh; âm lượng tổng được tự giảm khi tăng để tránh méo tiếng. Bật hoặc tắt equalizer có hiệu lực ngay, hơi ngắt tiếng một nhịp."
                    else "Drag a band to shape the sound; the overall level drops automatically when you boost, so it cannot clip. Switching the equalizer on or off takes effect at once with a brief gap.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                presets.LABELS.forEachIndexed { index, label ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text(label, Modifier.width(58.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.material3.Slider(
                            value = eqGains[index],
                            onValueChange = { value ->
                                val updated = eqGains.toMutableList().also { it[index] = kotlin.math.round(value) }
                                eqGains = updated
                                equalizerPreset = presets.CUSTOM
                                playerPrefs.edit().putString(presets.KEY_PRESET, presets.CUSTOM).putString(presets.KEY_GAINS, presets.serialize(updated)).apply()
                            },
                            valueRange = presets.MIN_GAIN_DB..presets.MAX_GAIN_DB,
                            steps = (presets.MAX_GAIN_DB - presets.MIN_GAIN_DB).toInt() - 1,
                            enabled = !usbHiFiEnabled && equalizerEnabled,
                            modifier = Modifier.weight(1f),
                        )
                        Text("%+d dB".format(eqGains[index].toInt()), Modifier.width(58.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        SettingsSectionLabel(if (vi) "Chuẩn hóa âm lượng" else "Volume normalization")
        SettingsGroup {
            SettingsBlock {
                Text("ReplayGain", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (usbHiFiEnabled) (if (vi) "Tạm tắt vì USB Hi-Fi đang bật để giữ nguyên tín hiệu"
                    else "Disabled while USB Hi-Fi keeps the signal untouched")
                    else (if (vi) "Đọc thẻ ReplayGain trong file và chỉ giảm âm lượng bài quá to; bài nhỏ giữ nguyên, không bao giờ gây méo tiếng"
                    else "Reads the ReplayGain tags in the file and only turns loud tracks down; quiet tracks stay as they are, so it never clips"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SettingsSegmented(
                    listOf("off" to (if (vi) "Tắt" else "Off"), "track" to (if (vi) "Theo bài" else "Track"), "album" to (if (vi) "Theo album" else "Album")),
                    replayGainMode, enabled = !usbHiFiEnabled,
                ) { replayGainMode = it; playerPrefs.edit().putString(hires.vppdangngoan.vthiresaudio.playback.mediaservice.ReplayGainSettings.KEY_MODE, it).apply() }
            }
            SettingsDivider()
            SettingsBlock {
                Text(if (vi) "Bài không có thẻ ReplayGain" else "Tracks without a ReplayGain tag", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SettingsSegmented(
                    listOf("0" to "0 dB", "-3" to "−3 dB", "-6" to "−6 dB"),
                    replayGainUntagged.toString(), enabled = !usbHiFiEnabled && replayGainMode != "off",
                ) { replayGainUntagged = it.toInt(); playerPrefs.edit().putInt(hires.vppdangngoan.vthiresaudio.playback.mediaservice.ReplayGainSettings.KEY_UNTAGGED_DB, it.toInt()).apply() }
            }
        }

        SettingsSectionLabel(if (vi) "Phát lại" else "Playback")
        SettingsGroup {
            SettingsSwitchRow(
                if (vi) "Bỏ qua khoảng lặng" else "Skip silence",
                if (vi) "Tự động rút ngắn đoạn im lặng dài · chỉ áp dụng với nhạc 16-bit, tắt khi bật USB Hi-Fi" else "Shortens long silent sections · 16-bit audio only, off while USB Hi-Fi is on",
                silenceSkippingEnabled,
            ) {
                silenceSkippingEnabled = it
                playerPrefs.edit().putBoolean("silence_skipping_enabled", it).apply()
            }
        }

        SettingsSectionLabel(if (vi) "Nhạc trực tuyến" else "Music streaming")
        SettingsGroup {
            SettingsSwitchRow(
                title = if (vi) "Tiết kiệm dữ liệu Navidrome" else "Navidrome data saver",
                summary = if (usbHiFiEnabled && usbStrictEnabled) {
                    if (vi) "USB Hi-Fi Strict đang ưu tiên bản gốc. Lựa chọn AAC 128 kbps được lưu và áp dụng khi tắt Strict."
                    else "USB Hi-Fi Strict uses originals. AAC 128 kbps is saved and applies when Strict is off."
                } else {
                    if (vi) "Bật: AAC 128 kbps, khoảng 58 MB/giờ âm thanh. Tắt: chất lượng gốc. Ưu tiên cache; Smart Cache ngừng tải mới từ Navidrome. Tải offline thủ công giữ bản gốc. Máy chủ cần hỗ trợ AAC."
                    else "On: AAC 128 kbps, about 58 MB/hour of audio. Off: original quality. Cache is preferred; automatic Navidrome downloads pause. Manual offline downloads stay original. Server AAC support required."
                },
                checked = navidromeDataSaver,
            ) {
                navidromeDataSaver = it
                playerPrefs.edit().putBoolean(hires.vppdangngoan.vthiresaudio.playback.mediaservice.NavidromeStreamingSettings.KEY_DATA_SAVER, it).apply()
            }
        }
    }
}

internal fun themeModeLabel(mode: ThemeMode, vi: Boolean) = when (mode) {
    ThemeMode.SYSTEM -> if (vi) "Theo hệ thống" else "System"
    ThemeMode.LIGHT -> if (vi) "Sáng" else "Light"
    ThemeMode.DARK -> if (vi) "Tối" else "Dark"
}

@Composable
fun AppearanceSettingsScreen(
    vietnamese: Boolean,
    themeMode: ThemeMode,
    visualMode: Boolean,
    onThemeChange: (ThemeMode) -> Unit,
    onVietnameseChange: (Boolean) -> Unit,
    onVisualModeChange: (Boolean) -> Unit,
    dynamicColor: Boolean = false,
    onDynamicColorChange: (Boolean) -> Unit = {},
    pureBlack: Boolean = false,
    onPureBlackChange: (Boolean) -> Unit = {},
) {
    val vi = vietnamese
    SettingsPage(
        overline = if (vi) "CHUNG" else "GENERAL",
        title = if (vi) "Giao diện & ngôn ngữ" else "Appearance & language",
        subtitle = if (vi) "Tùy chỉnh cách hiển thị của ứng dụng" else "Customize how the app looks",
    ) {
        SettingsSectionLabel(if (vi) "Chủ đề" else "Theme")
        SettingsGroup {
            SettingsBlock {
                SettingsSegmented(ThemeMode.entries.map { it.key to themeModeLabel(it, vi) }, themeMode.key) { key -> onThemeChange(ThemeMode.entries.first { it.key == key }) }
            }
            SettingsDivider()
            SettingsSwitchRow(
                if (vi) "Nền đen tuyệt đối" else "Pure black background",
                if (vi) "Khi giao diện tối: tiết kiệm pin trên màn hình OLED" else "In the dark theme: saves battery on OLED screens",
                pureBlack,
                onCheckedChange = onPureBlackChange,
            )
            SettingsDivider()
            SettingsSwitchRow(
                if (vi) "Hiệu ứng trực quan" else "Visual effects",
                if (vi) "Nền theo màu ảnh bìa, đĩa xoay và chuyển cảnh" else "Artwork-tinted background, spinning disc and transitions",
                visualMode,
                onCheckedChange = onVisualModeChange,
            )
            SettingsDivider()
            val dynamicSupported = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
            SettingsSwitchRow(
                if (vi) "Màu động (Material You)" else "Dynamic color (Material You)",
                if (dynamicSupported) (if (vi) "Lấy màu từ hình nền của hệ thống thay cho bảng màu của ứng dụng" else "Use colors from the system wallpaper instead of the app palette")
                else (if (vi) "Cần Android 12 trở lên" else "Requires Android 12 or newer"),
                checked = dynamicSupported && dynamicColor,
                enabled = dynamicSupported,
            ) { onDynamicColorChange(it) }
        }

        SettingsSectionLabel(if (vi) "Ngôn ngữ" else "Language")
        SettingsGroup {
            SettingsBlock {
                SettingsSegmented(listOf("vi" to "Tiếng Việt", "en" to "English"), if (vietnamese) "vi" else "en") { onVietnameseChange(it == "vi") }
            }
        }
    }
}


/**
 * Removes a local folder source: stops its scan, deletes its library rows, prunes cover files no
 * longer referenced and returns the folder grant. Runs outside the screen's scope so leaving the
 * page cannot stop it halfway.
 */
private fun removeLocalSource(
    context: android.content.Context,
    workManager: androidx.work.WorkManager,
    sourceDao: hires.vppdangngoan.vthiresaudio.core.database.MusicSourceDao,
    source: hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity,
) {
    val app = context.applicationContext
    workManager.cancelUniqueWork(hires.vppdangngoan.vthiresaudio.source.local.LocalScanScheduler.uniqueName(source.id))
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
        runCatching {
            hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.maintain {
                sourceDao.removeSourceAndLibrary(source.id)
                hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.prune(
                    app, hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(app).artworkDao().storedPaths(),
                )
            }
        }.onFailure { hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog.record(app, "remove-source", it) }
        val uri = android.net.Uri.parse(source.rootUri)
        if (uri.scheme == "content") {
            // Release exactly the flags that were persisted; asking for more throws and keeps the grant.
            app.contentResolver.persistedUriPermissions.filter { it.uri == uri }.forEach { grant ->
                val flags = (if (grant.isReadPermission) android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                    (if (grant.isWritePermission) android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                runCatching { app.contentResolver.releasePersistableUriPermission(uri, flags) }
            }
        }
    }
}
