package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun LyricSyncDialog(lyrics: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var offsetText by remember { mutableStateOf("0") }
    val offsetSeconds = offsetText.replace(',', '.').toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Đồng bộ lyric", "Shift lyrics")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Nhập số giây cần điều chỉnh. Số dương làm lyric hiện trễ hơn, số âm làm lyric hiện sớm hơn.", "Enter the number of seconds. A positive number shows the lyrics later, a negative one earlier."))
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { offsetText = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '+' || ch == '.' || ch == ',' }.take(8) },
                    label = { Text(tr("Độ lệch (giây)", "Shift (seconds)")) },
                    placeholder = { Text(tr("Ví dụ: 1.5 hoặc -2", "For example 1.5 or -2")) },
                    singleLine = true,
                )
                Text(tr("Điều chỉnh nhanh", "Quick steps"), style = MaterialTheme.typography.labelLarge)
                listOf(-2.0, -1.0, -0.5, 0.5, 1.0, 2.0).chunked(3).forEach { deltas ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    deltas.forEach { delta ->
                        OutlinedButton(
                            onClick = {
                                val current = offsetText.replace(',', '.').toDoubleOrNull() ?: 0.0
                                val next = (current + delta).let { if (kotlin.math.abs(it) < 0.001) 0.0 else it }
                                offsetText = if (next == 0.0) "0" else next.toString().removeSuffix(".0")
                            },
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                        ) { Text(if (delta > 0) "+${delta.toString().removeSuffix(".0")}s" else "${delta.toString().removeSuffix(".0")}s") }
                    }
                }
                }
                Text(tr("Chỉ các dòng có mốc thời gian LRC sẽ được thay đổi; phần lời và thông tin bài hát được giữ nguyên.", "Only the times change; the words and the song details stay as they are."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (offsetSeconds != null) onSave(shiftLrc(lyrics, offsetSeconds)) },
                enabled = offsetSeconds != null,
            ) { Text(tr("Lưu trực tiếp", "Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Hủy", "Cancel")) } },
    )
}

internal fun shiftLrc(content: String, offsetSeconds: Double): String {
    // Line stamps [mm:ss.xx] and Enhanced LRC word tags <mm:ss.xx> move together.
    val timestamp = Regex("([\\[<])(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?([\\]>])")
    val offsetMs = (offsetSeconds * 1000.0).roundToInt().toLong()
    return content.lineSequence().joinToString("\n") { line ->
        timestamp.replace(line) { match ->
            val fraction = match.groupValues[4]
            val fractionMs = when (fraction.length) {
                1 -> fraction.toLong() * 100
                2 -> fraction.toLong() * 10
                else -> fraction.take(3).toLongOrNull() ?: 0L
            }
            val originalMs = match.groupValues[2].toLong() * 60_000L + match.groupValues[3].toLong() * 1_000L + fractionMs
            val shiftedMs = (originalMs + offsetMs).coerceAtLeast(0L)
            val minutes = shiftedMs / 60_000L
            val seconds = (shiftedMs % 60_000L) / 1_000L
            val centiseconds = (shiftedMs % 1_000L) / 10L
            val close = if (match.groupValues[1] == "<") ">" else "]"
            "%s%02d:%02d.%02d%s".format(match.groupValues[1], minutes, seconds, centiseconds, close)
        }
    }
}

data class LrcLine(val timeMs: Long, val text: String, val words: List<LyricWord>? = null)

/**
 * Nguồn phân tích LRC duy nhất cho UI player: ủy thác cho [LyricsParser] để regex,
 * chuẩn fraction (1 chữ số = trăm ms, 2 = chục ms, 3 = ms), lọc dòng trống và sắp xếp
 * chỉ tồn tại một nơi. Giữ kiểu [LrcLine] (timeMs non-null) vì UI cần phép tính index.
 */
internal fun parseLrc(content: String): List<LrcLine> =
    LyricsParser.parse(content).mapNotNull { line ->
        val timeMs = line.timeMs ?: return@mapNotNull null
        LrcLine(timeMs, line.text, line.words)
    }

/**
 * Chọn dòng dịch hiển thị theo khoảng cách gần nhất (nearest) tới mốc neo, khác với
 * [LyricsParser.currentLine] (dòng mới nhất đã qua — latest-passed) dùng cho lời gốc.
 * Giữ nearest cho bản dịch vì file dịch thường thưa dòng; latest-passed sẽ treo một
 * câu dịch cũ trong khi lời gốc đã chuyển nhiều dòng.
 */
internal fun nearestTranslatedText(
    translatedLines: List<LrcLine>,
    anchorMs: Long,
    plainLines: List<String>,
    plainIndex: Int,
): String? = translatedLines.minByOrNull { kotlin.math.abs(it.timeMs - anchorMs) }?.text
    ?: plainLines.getOrNull(plainIndex)
