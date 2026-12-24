package hires.vppdangngoan.vthiresaudio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Subject
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.compose.material.icons.outlined.Description
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery

/**
 * Root of the settings tree. Groups:
 *  General → Appearance
 *  Audio → Playback, Output & USB Hi-Fi
 *  Library & sources → Local folders, Network servers, Lyrics
 *  Data & system → Background tasks, Offline & backup, Diagnostics
 */
@Composable
fun SettingsOverviewScreen(vietnamese: Boolean, themeMode: hires.vppdangngoan.vthiresaudio.core.common.ThemeMode, navController: NavController) {
    val vi = vietnamese
    val context = LocalContext.current
    val workManager = remember(context) { WorkManager.getInstance(context) }
    val runningWork by remember(workManager) {
        workManager.getWorkInfosFlow(WorkQuery.fromStates(WorkInfo.State.RUNNING))
    }.collectAsState(emptyList())
    val runningCount = runningWork.size
    fun open(route: String) = navController.navigate(route) { launchSingleTop = true }

    SettingsPage(
        overline = if (vi) "TUỲ CHỈNH" else "PREFERENCES",
        title = if (vi) "Cài đặt" else "Settings",
    ) {
        if (runningCount > 0) RunningTasksBanner(vi, runningCount) { open(SettingsRoutes.TASKS) }

        SettingsSectionLabel(if (vi) "Chung" else "General")
        SettingsGroup {
            SettingsNavRow(
                if (vi) "Giao diện & ngôn ngữ" else "Appearance & language",
                listOf(themeModeLabel(themeMode, vi), if (vi) "Tiếng Việt" else "English").joinToString(" · "),
                Icons.Outlined.Palette, SettingsAccents.Violet,
            ) { open(SettingsRoutes.APPEARANCE) }
        }

        SettingsSectionLabel(if (vi) "Âm thanh" else "Audio")
        SettingsGroup {
            SettingsNavRow(
                if (vi) "Phát nhạc" else "Playback",
                if (vi) "Equalizer, bỏ qua khoảng lặng" else "Equalizer, skip silence",
                Icons.Outlined.Tune, SettingsAccents.Rose,
            ) { open(SettingsRoutes.PLAYBACK) }
            SettingsDivider()
            SettingsNavRow(
                if (vi) "Đầu ra & USB Hi-Fi" else "Output & USB Hi-Fi",
                if (vi) "DAC, bit-perfect, AAudio" else "DAC, bit-perfect, AAudio",
                Icons.Outlined.Headphones, SettingsAccents.Gold,
            ) { open(SettingsRoutes.AUDIO_OUTPUT) }
        }

        SettingsSectionLabel(if (vi) "Thư viện & nguồn nhạc" else "Library & sources")
        SettingsGroup {
            SettingsNavRow(
                if (vi) "Thư mục trên máy" else "Local folders",
                if (vi) "Thêm thư mục, quét bộ nhớ, cập nhật cover" else "Add folders, scan storage, update covers",
                Icons.Outlined.FolderOpen, SettingsAccents.Teal,
            ) { open(SettingsRoutes.LIBRARY) }
            SettingsDivider()
            SettingsNavRow(
                if (vi) "Máy chủ mạng" else "Network servers",
                "Navidrome · SMB · WebDAV",
                Icons.Outlined.Cloud, SettingsAccents.Cyan,
            ) { open(SettingsRoutes.SOURCES) }
            SettingsDivider()
            SettingsNavRow(
                "Lyrics",
                if (vi) "Tải, dịch hàng loạt và ngôn ngữ dịch" else "Bulk download, translation and language",
                Icons.AutoMirrored.Outlined.Subject, SettingsAccents.Violet,
            ) { open(SettingsRoutes.LYRICS) }
        }

        SettingsSectionLabel(if (vi) "Dữ liệu & hệ thống" else "Data & system")
        SettingsGroup {
            SettingsNavRow(
                if (vi) "Tác vụ nền" else "Background tasks",
                if (vi) "Theo dõi quét, đồng bộ, lyric · hiệu năng" else "Scans, sync, lyrics · performance",
                Icons.Outlined.Sync, SettingsAccents.Orange,
                badge = runningCount.takeIf { it > 0 }?.toString(),
            ) { open(SettingsRoutes.TASKS) }
            SettingsDivider()
            SettingsNavRow(
                if (vi) "Offline & sao lưu" else "Offline & backup",
                if (vi) "Cache, nhạc đã tải, sao lưu và phục hồi" else "Cache, downloads, backup and restore",
                Icons.Outlined.Storage, SettingsAccents.Teal,
            ) { open(SettingsRoutes.OFFLINE) }
            SettingsDivider()
            SettingsNavRow(
                if (vi) "Chẩn đoán" else "Diagnostics",
                if (vi) "Log phát nhạc và báo cáo lỗi" else "Playback log and error report",
                Icons.Outlined.MonitorHeart, SettingsAccents.Rose,
            ) { open(SettingsRoutes.DIAGNOSTICS) }
            SettingsDivider()
            SettingsNavRow(
                if (vi) "Giấy phép mã nguồn mở" else "Open source licences",
                if (vi) "Thư viện sử dụng và ghi nguồn Google Dịch" else "Libraries used and Google Translate notice",
                Icons.Outlined.Description, SettingsAccents.Violet,
            ) { open(SettingsRoutes.LICENSES) }
        }
    }
}

@Composable
private fun RunningTasksBanner(vi: Boolean, count: Int, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(scheme.primary.copy(alpha = .22f), scheme.tertiary.copy(alpha = .12f))))
            .border(1.dp, scheme.primary.copy(alpha = .35f), shape)
            .clickable(onClick = onClick)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconTile(Icons.Outlined.Sync, scheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (vi) "$count tác vụ đang chạy" else "$count tasks running", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                Text(if (vi) "Chạm để xem tiến độ hoặc dừng" else "Tap to see progress or stop", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(50)), color = scheme.primary, trackColor = Color.Transparent)
    }
}

/** Network servers: one entry per protocol. */
@Composable
fun MusicSourcesOverviewScreen(vietnamese: Boolean, navController: NavController) {
    val vi = vietnamese
    fun open(route: String) = navController.navigate(route) { launchSingleTop = true }
    SettingsPage(
        overline = if (vi) "CÀI ĐẶT" else "SETTINGS",
        title = if (vi) "Máy chủ mạng" else "Network servers",
        subtitle = if (vi) "Kết nối thư viện nhạc trên máy chủ hoặc NAS" else "Connect libraries on a server or NAS",
    ) {
        SettingsSectionLabel(if (vi) "Máy chủ nhạc" else "Music server")
        SettingsGroup {
            SettingsNavRow("Navidrome", if (vi) "Đồng bộ thư viện, stream và nhạc tải về" else "Library sync, streaming and downloads", Icons.Outlined.LibraryMusic, SettingsAccents.Violet) { open(SettingsRoutes.NAVIDROME) }
        }
        SettingsSectionLabel(if (vi) "Chia sẻ tệp" else "File shares")
        SettingsGroup {
            SettingsNavRow("SMB", if (vi) "Thư mục chia sẻ Windows / NAS" else "Windows / NAS shared folders", Icons.Outlined.FolderOpen, SettingsAccents.Cyan) { open(SettingsRoutes.SMB) }
            SettingsDivider()
            SettingsNavRow("WebDAV", if (vi) "Máy chủ WebDAV, Nextcloud…" else "WebDAV servers, Nextcloud…", Icons.Outlined.CloudQueue, SettingsAccents.Teal) { open(SettingsRoutes.WEBDAV) }
        }
    }
}

/** Every settings route in one place, so MainActivity and pages agree on names. */
object SettingsRoutes {
    const val ROOT = "settings"
    const val APPEARANCE = "settings-appearance"
    const val PLAYBACK = "settings-playback"
    const val AUDIO_OUTPUT = "audio-output"
    const val LIBRARY = "settings-library"
    const val SOURCES = "settings-sources"
    const val NAVIDROME = "navidrome"
    const val SMB = "remote-smb"
    const val WEBDAV = "remote-webdav"
    const val LYRICS = "settings-lyrics"
    const val TASKS = "settings-tasks"
    const val OFFLINE = "offline-cache"
    const val DIAGNOSTICS = "diagnostics"
    const val DUPLICATES = "duplicates"
    const val LICENSES = "settings-licenses"

    /** Legacy routes kept so old deep links / back stacks still resolve. */
    const val LEGACY_ADVANCED = "settings-advanced"
    const val LEGACY_REMOTE = "remote-sources"

    val all = setOf(APPEARANCE, PLAYBACK, AUDIO_OUTPUT, LIBRARY, SOURCES, NAVIDROME, SMB, WEBDAV, LYRICS, TASKS, OFFLINE, DIAGNOSTICS, DUPLICATES, LICENSES, LEGACY_ADVANCED, LEGACY_REMOTE)
}
