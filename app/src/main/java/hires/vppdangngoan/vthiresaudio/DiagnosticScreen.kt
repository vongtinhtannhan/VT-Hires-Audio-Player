package hires.vppdangngoan.vthiresaudio

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import java.util.Locale

@Composable
fun DiagnosticScreen(controller: PlaybackController, vietnamese: Boolean = true) {
    val context = LocalContext.current
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    val progress by controller.progress.collectAsStateWithLifecycle()
    val report = remember(snapshot) { buildDiagnosticReport(context, snapshot.errorMessage, snapshot.currentUri) }
    val logs = DiagnosticLog.read(context)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (vietnamese) "Trung tâm chẩn đoán" else "Diagnostics", style = MaterialTheme.typography.headlineLarge)
        Text(if (vietnamese) "Thông tin này không chứa mật khẩu hoặc token." else "This report contains no passwords or tokens.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (vietnamese) "Playback hiện tại" else "Current playback", style = MaterialTheme.typography.titleMedium)
                Text(snapshot.errorMessage?.let { "Lỗi: $it" } ?: if (snapshot.currentUri == null) "Không có lỗi phát nhạc" else "Đang phát: ${snapshot.currentTitle.orEmpty()}")
                Text("Queue: ${snapshot.queue.size} · Position: ${progress.positionMs} ms")
            }
        }
        Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (vietnamese) "Thiết bị" else "Device", style = MaterialTheme.typography.titleMedium)
                Text("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                Text("${Build.MANUFACTURER} ${Build.MODEL}")
                Text("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                Text("Locale: ${Locale.getDefault().toLanguageTag()}")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { shareDiagnosticReport(context, report) }, modifier = Modifier.weight(1f)) { Text(if (vietnamese) "Xuất báo cáo" else "Export report") }
            OutlinedButton(onClick = { DiagnosticLog.clear(context) }, modifier = Modifier.weight(1f)) { Text(if (vietnamese) "Xóa log" else "Clear log") }
        }
        Card(Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (vietnamese) "Log chạy/lỗi playback" else "Playback run/error log", style = MaterialTheme.typography.titleMedium)
                Text(if (logs.isBlank()) "Chưa có log. Hãy phát nhạc rồi mở lại màn hình này." else logs, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private const val PREFS = "diagnostic_events"

private fun buildDiagnosticReport(context: Context, playbackError: String?, currentUri: String?): String = buildString {
    appendLine("VT Hires Audio diagnostics")
    appendLine("Android: ${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}")
    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
    appendLine("Playback error: ${playbackError.orEmpty()}")
    appendLine("Current source: ${currentUri?.substringBefore("://").orEmpty()}")
    appendLine("Recent events:")
    appendLine(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("events", "").orEmpty())
}

private fun shareDiagnosticReport(context: Context, report: String) {
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, report) }, "Share diagnostics"))
}
