package hires.vppdangngoan.vthiresaudio

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.feature.player.OfflineLyricsTranslator
import java.util.Locale

/** Name in the app's language; a stored code nobody knows shows as it is. */
internal fun translationLanguageName(code: String, vi: Boolean): String =
    Locale.forLanguageTag(code.trim()).getDisplayLanguage(if (vi) Locale("vi") else Locale.ENGLISH)
        .ifBlank { code }.replaceFirstChar { it.uppercase() }

@Composable
internal fun TranslationLanguageDialog(vi: Boolean, selected: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val languages = remember(vi) {
        val collator = java.text.Collator.getInstance(if (vi) Locale("vi") else Locale.ENGLISH)
        OfflineLyricsTranslator.supportedLanguages().map { it to translationLanguageName(it, vi) }
            // The app's own two languages first.
            .sortedWith(compareBy<Pair<String, String>> { listOf("vi", "en").indexOf(it.first).let { at -> if (at < 0) 2 else at } }.thenBy(collator) { it.second })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (vi) "Dịch lời sang" else "Translate lyrics into") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(languages, key = { it.first }) { (code, name) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = code == selected, role = Role.RadioButton) { onSelect(code) }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = code == selected, onClick = null)
                        Text(name, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(if (vi) "Huỷ" else "Cancel") } },
    )
}
