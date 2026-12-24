package hires.vppdangngoan.vthiresaudio

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

data class LicenseGroup(val name: String, val source: String, val libraries: List<String>)

/** `assets/licenses/libraries.txt`: a `[licence|text file or URL]` line, then its libraries. */
fun parseLicenseList(text: String): List<LicenseGroup> {
    val groups = mutableListOf<Pair<List<String>, MutableList<String>>>()
    text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
        if (line.startsWith("[")) groups += line.removeSurrounding("[", "]").split('|') to mutableListOf()
        else groups.lastOrNull()?.second?.add(line)
    }
    return groups.map { (head, libraries) -> LicenseGroup(head[0], head[1], libraries) }
}

// Wording required by https://cloud.google.com/translate/attribution; it stays in English.
private const val GOOGLE_TRANSLATION_DISCLAIMER =
    "THIS SERVICE MAY CONTAIN TRANSLATIONS POWERED BY GOOGLE. GOOGLE DISCLAIMS ALL WARRANTIES RELATED TO THE " +
        "TRANSLATIONS, EXPRESS OR IMPLIED, INCLUDING ANY WARRANTIES OF ACCURACY, RELIABILITY, AND ANY IMPLIED " +
        "WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT."

@Composable
fun LicensesScreen(vietnamese: Boolean) {
    val vi = vietnamese
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    fun asset(name: String) = context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
    val groups = remember { parseLicenseList(asset("libraries.txt")) }
    var openText by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(source: String) {
        if (source.startsWith("https://")) runCatching { uriHandler.openUri(source) } else openText = source
    }

    SettingsPage(
        overline = if (vi) "CÀI ĐẶT" else "SETTINGS",
        title = if (vi) "Giấy phép mã nguồn mở" else "Open source licences",
    ) {
        SettingsSectionLabel("VT Hires Audio Player")
        SettingsGroup {
            SettingsNavRow("Apache License 2.0", if (vi) "Giấy phép của ứng dụng này" else "The licence of this app", Icons.Outlined.Description, SettingsAccents.Violet) { open("Apache-2.0.txt") }
        }

        SettingsSectionLabel(if (vi) "Dịch lời bài hát" else "Lyric translation")
        SettingsGroup {
            SettingsBlock {
                Text(
                    if (vi) "Ứng dụng dùng Google Translate service (ML Kit) để dịch lời ngay trên máy."
                    else "This app uses the Google Translate service (ML Kit) to translate lyrics on the device.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton({ open("https://cloud.google.com/translate") }) { Text("cloud.google.com/translate") }
                Text(GOOGLE_TRANSLATION_DISCLAIMER, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        groups.forEach { group ->
            SettingsSectionLabel(group.name)
            SettingsGroup {
                SettingsNavRow(
                    if (vi) "Xem giấy phép" else "View licence",
                    if (vi) "${group.libraries.size} thư viện" else "${group.libraries.size} libraries",
                    Icons.Outlined.Description, SettingsAccents.Teal,
                ) { open(group.source) }
                SettingsDivider()
                SettingsBlock {
                    Text(group.libraries.joinToString("\n"), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    openText?.let { name ->
        val paragraphs = remember(name) { asset(name).split("\n\n") }
        AlertDialog(
            onDismissRequest = { openText = null },
            confirmButton = { TextButton({ openText = null }) { Text(if (vi) "Đóng" else "Close") } },
            text = { LazyColumn { items(paragraphs) { Text(it, Modifier.padding(bottom = 10.dp), style = MaterialTheme.typography.bodySmall) } } },
        )
    }
}
