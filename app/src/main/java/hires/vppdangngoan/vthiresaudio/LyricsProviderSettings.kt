package hires.vppdangngoan.vthiresaudio

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsProviders

/** Where lyrics are looked up, in order: a synced lyric from an earlier source wins over a later one. */
@Composable
fun LyricsProviderSettings(vi: Boolean) {
    val context = LocalContext.current
    var providers by remember { mutableStateOf(LyricsProviders.settings(context)) }
    fun update(next: List<Pair<String, Boolean>>) {
        providers = next
        LyricsProviders.save(context, next)
    }
    fun move(from: Int, to: Int) {
        if (to !in providers.indices) return
        update(providers.toMutableList().also { it.add(to, it.removeAt(from)) })
    }
    fun title(id: String) = when (id) {
        LyricsProviders.EMBEDDED -> if (vi) "Lời nhúng trong file" else "Embedded in the file"
        else -> "LRCLIB"
    }
    fun summary(id: String) = when (id) {
        LyricsProviders.EMBEDDED -> if (vi) "Đọc lời lưu trong thẻ ID3 (MP3) hoặc FLAC; chạy offline, chỉ file trên máy" else "Reads lyrics stored in ID3 (MP3) or FLAC tags; works offline, local files only"
        else -> if (vi) "Tìm trực tuyến theo tên bài, nghệ sĩ và độ dài; có lời đồng bộ theo dòng" else "Online lookup by title, artist and length; line-synced lyrics"
    }
    SettingsSectionLabel(if (vi) "Nguồn lời bài hát" else "Lyrics sources")
    SettingsGroup {
        providers.forEachIndexed { index, (id, enabled) ->
            if (index > 0) SettingsDivider()
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title(id), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(summary(id), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { move(index, index - 1) }, enabled = index > 0) { Icon(Icons.Outlined.KeyboardArrowUp, if (vi) "Lên" else "Move up") }
                IconButton(onClick = { move(index, index + 1) }, enabled = index < providers.lastIndex) { Icon(Icons.Outlined.KeyboardArrowDown, if (vi) "Xuống" else "Move down") }
                Switch(checked = enabled, onCheckedChange = { on -> update(providers.map { if (it.first == id) id to on else it }) })
            }
        }
    }
    Text(
        if (vi) "Nguồn đứng trước được hỏi trước. Lời đồng bộ (có mốc thời gian) từ bất kỳ nguồn nào được ưu tiên hơn lời thường; nếu không có lời đồng bộ thì dùng lời thường tìm thấy đầu tiên."
        else "Sources are asked top to bottom. Time-synced lyrics from any source beat plain text; if none is synced, the first plain lyric found is used.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
