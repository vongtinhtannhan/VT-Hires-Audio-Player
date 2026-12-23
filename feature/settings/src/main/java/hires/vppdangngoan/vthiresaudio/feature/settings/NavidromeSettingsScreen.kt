package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeClient
import hires.vppdangngoan.vthiresaudio.source.navidrome.subsonicCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf

@Composable
fun NavidromeSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { NavidromeCredentialStore(context) }
    val saved = remember { store.load() }
    var server by remember { mutableStateOf(saved.server) }
    var username by remember { mutableStateOf(saved.username) }
    var password by remember { mutableStateOf(saved.password) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val workManager = remember(context) { WorkManager.getInstance(context) }
    val syncWorks by remember { workManager.getWorkInfosForUniqueWorkFlow(NavidromeSyncWorker.UNIQUE_WORK) }.collectAsState(emptyList())
    val syncInfo = syncWorks.firstOrNull()
    val syncActive = syncInfo?.state == WorkInfo.State.RUNNING || syncInfo?.state == WorkInfo.State.ENQUEUED || syncInfo?.state == WorkInfo.State.BLOCKED
    fun normalizedServer() = server.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
    fun show(message: String) {
        status = message
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
    }
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Navidrome", style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
        OutlinedTextField(server, { server = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        CleartextWarning(server)
        OutlinedTextField(username, { username = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        Button(onClick = {
            val result = store.save(normalizedServer(), username.trim(), password)
            show(if (result.isSuccess) "Settings saved securely" else "Could not securely save settings: ${result.exceptionOrNull()?.message ?: "KeyStore unavailable"}")
        }, enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Save settings") }
        Button(onClick = {
            scope.launch {
                busy = true
                status = "Testing connection..."
                val safeServer = normalizedServer()
                val saveWarning = store.save(safeServer, username.trim(), password).exceptionOrNull()?.let {
                    " (Connected, but this device could not securely save the password)"
                }.orEmpty()
                val result = runCatching {
                    val credentials = subsonicCredentials(password)
                    val response = withContext(Dispatchers.IO) { NavidromeClient(safeServer).api.ping(username.trim(), credentials.token, credentials.salt) }
                    val payload = requireNotNull(response.subsonicResponse) { "Server did not return a valid Subsonic JSON response" }
                    if (payload.status.equals("ok", true)) "Connection successful$saveWarning"
                    else "Server rejected connection: ${payload.error?.message ?: payload.status}"
                }.getOrElse { "Connection failed: ${it.message ?: "unknown error"}" }
                busy = false
                show(result)
            }
        }, enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Test connection") }
        Button(onClick = {
            val safeServer = normalizedServer()
            store.save(safeServer, username.trim(), password)
            val request = OneTimeWorkRequestBuilder<NavidromeSyncWorker>()
                .setInputData(workDataOf(NavidromeSyncWorker.KEY_SERVER to safeServer, NavidromeSyncWorker.KEY_USERNAME to username.trim()))
                .let { hires.vppdangngoan.vthiresaudio.source.navidrome.waitForNetwork(it) }
                .build()
            TaskControl.setPaused(context, TaskControl.NAVIDROME, false)
            workManager.enqueueUniqueWork(NavidromeSyncWorker.UNIQUE_WORK, ExistingWorkPolicy.REPLACE, request)
            status = "Navidrome sync queued"
        }, enabled = !busy && server.isNotBlank() && username.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(if (syncActive) "Restart sync" else "Sync library") }
        NavidromeSyncStatus(syncInfo)
        if (syncActive) {
            OutlinedButton(onClick = { workManager.cancelUniqueWork(NavidromeSyncWorker.UNIQUE_WORK) }, modifier = Modifier.fillMaxWidth()) { Text("Stop sync") }
        }
        if (busy) {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.padding(4.dp))
                Text(status, modifier = Modifier.padding(top = 12.dp))
            }
        } else if (status.isNotBlank()) {
            Text(status, color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun NavidromeSyncStatus(info: WorkInfo?) {
    if (info == null) return
    val data = if (info.state.isFinished) info.outputData else info.progress
    val stage = data.getString(NavidromeSyncWorker.KEY_STAGE).orEmpty()
    val album = data.getInt(NavidromeSyncWorker.KEY_ALBUM_INDEX, 0)
    val total = data.getInt(NavidromeSyncWorker.KEY_TOTAL_ALBUMS, 0)
    val imported = data.getInt(NavidromeSyncWorker.KEY_IMPORTED, 0)
    val covers = data.getInt(NavidromeSyncWorker.KEY_COVERS, 0)
    val lyrics = data.getInt(NavidromeSyncWorker.KEY_LYRICS, 0)
    val currentAlbum = data.getString(NavidromeSyncWorker.KEY_CURRENT_ALBUM).orEmpty()
    val currentTrack = data.getString(NavidromeSyncWorker.KEY_CURRENT_TRACK).orEmpty()
    val active = info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.BLOCKED
    if (active) {
        if (total > 0) LinearProgressIndicator(progress = { album.toFloat() / total }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        val stageLabel = when (stage) {
            "connecting" -> "Đang kết nối và xác thực…"
            "loading_albums" -> "Đang tải danh sách album…"
            "loading_songs" -> "Đang tải danh sách bài hát…"
            "syncing" -> "Đang đồng bộ album $album/$total"
            "lyrics" -> "Đang tải lời bài hát $album/$total"
            else -> if (info.state == WorkInfo.State.ENQUEUED) "Đang chờ mạng để đồng bộ…" else "Đang chuẩn bị đồng bộ…"
        }
        Text(stageLabel, style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
        if (currentAlbum.isNotBlank()) Text("Album: $currentAlbum", maxLines = 1)
        if (currentTrack.isNotBlank()) Text("Bài hát: $currentTrack", maxLines = 1)
        Text("Đã nhập $imported bài · $covers cover · $lyrics lyric", color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Bạn có thể rời màn hình này; đồng bộ vẫn chạy nền.", style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
    } else {
        val message = when (info.state) {
            WorkInfo.State.SUCCEEDED -> "Đồng bộ hoàn tất: ${info.outputData.getInt(NavidromeSyncWorker.KEY_IMPORTED, 0)} bài hát."
            WorkInfo.State.FAILED -> "Đồng bộ thất bại: ${info.outputData.getString(NavidromeSyncWorker.KEY_ERROR) ?: "Lỗi không xác định"}"
            WorkInfo.State.CANCELLED -> "Đã dừng đồng bộ Navidrome."
            else -> ""
        }
        if (message.isNotBlank()) Text(message, color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
    }
}
