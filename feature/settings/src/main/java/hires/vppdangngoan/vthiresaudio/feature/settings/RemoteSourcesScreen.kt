package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.*
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.MusicSourceEntity
import hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RemoteSourcesScreen(modifier: Modifier = Modifier, protocol: String? = null) {
    val context = LocalContext.current
    val db = remember { MusicDatabaseProvider.get(context) }
    val dao = remember { db.musicSourceDao() }
    val store = remember { RemoteSourceStore(context) }
    val scanner = remember { RemoteMusicScanner(context, db) }
    val scope = rememberCoroutineScope()
    val sources by dao.observeAll().collectAsState(emptyList())
    var type by remember(protocol) { mutableStateOf(protocol ?: "webdav") }
    val remotes = sources.filter { it.type.equals(type, true) }
    var name by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var share by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var domain by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var directoryChoices by remember { mutableStateOf<List<String>>(emptyList()) }
    var showDirectoryPicker by remember { mutableStateOf(false) }
    var editingSourceId by remember { mutableStateOf<Long?>(null) }

    fun editSource(source: MusicSourceEntity) {
        val config = store.load(source.id) ?: return
        editingSourceId = source.id
        type = config.type.lowercase()
        name = config.name
        server = config.server
        share = config.share
        path = config.path
        username = config.username
        password = config.password
        domain = config.domain
        status = "Đang chỉnh sửa ${config.name}"
    }

    fun draft(id: Long = -1) = RemoteSourceConfig(id, type, name.ifBlank { if (type == "smb") "SMB · $server/$share" else "WebDAV · $server" }, server.trim(), share.trim(), path.trim('/'), username.trim(), password, domain.trim())

    if (showDirectoryPicker) AlertDialog(
        onDismissRequest = { showDirectoryPicker = false },
        title = { Text(if (type == "smb") "Chọn Share SMB" else "Chọn thư mục gốc") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (type == "smb") "Chọn một thư mục ngoài cùng từ máy chủ SMB." else "Chọn một thư mục; ứng dụng sẽ quét cả các thư mục con.", style = MaterialTheme.typography.bodySmall)
                if (type != "smb") TextButton(onClick = { path = ""; showDirectoryPicker = false }) { Text("Gốc nguồn") }
                directoryChoices.forEach { folder ->
                    TextButton(onClick = { if (type == "smb") { share = folder; path = "" } else path = folder; showDirectoryPicker = false }, modifier = Modifier.fillMaxWidth()) { Text(folder, maxLines = 1) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showDirectoryPicker = false }) { Text("Đóng") } },
    )

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (type == "smb") "SMB" else "WebDAV", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text(if (type == "smb") "Kết nối thư mục SMB và quét thư viện trong nền." else "Kết nối WebDAV và quét thư viện trong nền.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, color = if (status.startsWith("Lỗi") || status.startsWith("SMB không") || status.startsWith("WebDAV không")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)

        if (protocol == null) SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("webdav" to "WebDAV", "smb" to "SMB").forEachIndexed { index, item ->
                SegmentedButton(selected = type == item.first, onClick = { type = item.first }, shape = SegmentedButtonDefaults.itemShape(index, 2)) { Text(item.second) }
            }
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Tên hiển thị") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(server, { server = it }, label = { Text(if (type == "smb") "Máy chủ / IP" else "URL WebDAV (https://…)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (type != "smb") CleartextWarning(server)
                OutlinedTextField(username, { username = it }, label = { Text("Tài khoản") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("Mật khẩu") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
                if (type == "smb") OutlinedTextField(domain, { domain = it }, label = { Text("Domain (không bắt buộc)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                if (type == "smb") {
                    OutlinedTextField(share, {}, label = { Text("Share / thư mục gốc đã chọn") }, modifier = Modifier.fillMaxWidth(), singleLine = true, readOnly = true)
                    TextButton(onClick = {
                        scope.launch {
                            busy = true
                            status = "Đang tải danh sách thư mục SMB..."
                            val result = runCatching { withContext(Dispatchers.IO) { scanner.smbRootFolders(draft()) } }
                            result.onSuccess { directoryChoices = it; showDirectoryPicker = true; status = "Đã tìm thấy ${it.size} thư mục ngoài cùng" }
                                .onFailure { status = "Lỗi đọc thư mục gốc SMB: ${it.message}" }
                            busy = false
                        }
                    }, enabled = !busy && server.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("Lấy thư mục gốc SMB") }
                }
                if (type != "smb") OutlinedTextField(path, { path = it }, label = { Text("Thư mục gốc (không bắt buộc)") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    trailingIcon = {
                        TextButton(onClick = {
                            scope.launch {
                                busy = true
                                status = "Đang tải cây thư mục..."
                                val result = runCatching { withContext(Dispatchers.IO) { scanner.directories(draft()) } }
                                result.onSuccess { directoryChoices = it; showDirectoryPicker = true; status = "Đã tải ${it.size} thư mục" }
                                    .onFailure { status = "Lỗi tải cây thư mục: ${it.message}" }
                                busy = false
                            }
                        }, enabled = !busy && server.isNotBlank() && (type != "smb" || share.isNotBlank())) { Text("Chọn cây") }
                    })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = {
                        scope.launch {
                            busy = true
                            status = if (type == "smb") "Đang kiểm tra SMB..." else "Đang kiểm tra WebDAV..."
                            status = runCatching { withContext(Dispatchers.IO) { scanner.test(draft()) } }
                                .getOrElse { error ->
                                    val message = error.message?.takeIf { it.isNotBlank() } ?: error.javaClass.simpleName
                                    if (type == "smb") "SMB không kết nối được: $message" else "WebDAV không kết nối được: $message"
                                }
                            busy = false
                        }
                    }, enabled = !busy && server.isNotBlank() && (type != "smb" || share.isNotBlank()), modifier = Modifier.weight(1f)) { Text(if (type == "smb") "Test SMB" else "Kiểm tra") }
                    Button(onClick = {
                        scope.launch(Dispatchers.IO) {
                            val config = draft(editingSourceId ?: -1L)
                            val root = if (type == "smb") "smb://${config.server}/${config.share}/${config.path}" else "webdav://${config.server.removePrefix("https://").removePrefix("http://")}/${config.path}"
                            val existing = dao.findByUri(root)
                            val id = editingSourceId ?: existing?.id ?: dao.upsert(MusicSourceEntity(name = config.name, type = type, rootUri = root))
                            if (editingSourceId != null || existing != null) dao.upsert(MusicSourceEntity(id = id, name = config.name, type = type, rootUri = root))
                            store.save(config.copy(sourceId = id))
                            withContext(Dispatchers.Main) {
                                editingSourceId = null
                                status = "Đã lưu nguồn ${config.name}"
                            }
                        }
                    }, enabled = server.isNotBlank() && (type != "smb" || share.isNotBlank()), modifier = Modifier.weight(1f)) { Text("Lưu nguồn") }
                }
            }
        }

        Text("Nguồn đã lưu", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        if (remotes.isEmpty()) Text(if (type == "smb") "Chưa có nguồn SMB." else "Chưa có nguồn WebDAV.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        remotes.forEach { source -> RemoteSourceCard(source, store, onEdit = { editSource(source) }) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RemoteSourceCard(source: MusicSourceEntity, store: RemoteSourceStore, onEdit: () -> Unit) {
    val context = LocalContext.current
    val db = remember { MusicDatabaseProvider.get(context) }
    val count by remember(source.id) { db.musicSourceDao().observeTrackCount(source.id) }.collectAsState(0)
    val workManager = remember { WorkManager.getInstance(context) }
    val works by remember(source.id) { workManager.getWorkInfosForUniqueWorkFlow(RemoteSourceScanWorker.uniqueName(source.id)) }.collectAsState(emptyList())
    val work = works.firstOrNull()
    val data = if (work?.state?.isFinished == true) work.outputData else work?.progress
    val scanned = data?.getInt(RemoteSourceScanWorker.KEY_SCANNED, 0) ?: 0
    val total = data?.getInt(RemoteSourceScanWorker.KEY_TOTAL, 0) ?: 0
    val imported = data?.getInt(RemoteSourceScanWorker.KEY_IMPORTED, 0) ?: 0
    val skipped = data?.getInt(RemoteSourceScanWorker.KEY_SKIPPED, 0) ?: 0
    val current = data?.getString(RemoteSourceScanWorker.KEY_CURRENT).orEmpty()
    val active = work?.state == WorkInfo.State.RUNNING || work?.state == WorkInfo.State.ENQUEUED
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("Gỡ nguồn ${source.name}?") }, text = { Text("$count bài sẽ bị gỡ khỏi thư viện. Không xóa file trên máy chủ.") }, confirmButton = { Button(onClick = { confirmDelete = false; workManager.cancelUniqueWork(RemoteSourceScanWorker.uniqueName(source.id)); scope.launch(Dispatchers.IO) { hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.maintain { db.musicSourceDao().removeSourceAndLibrary(source.id); ArtworkFileStore.prune(context, db.artworkDao().storedPaths()); store.delete(source.id) } } }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text("Gỡ nguồn") } }, dismissButton = { OutlinedButton(onClick = { confirmDelete = false }) { Text("Hủy") } })
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) { Text(source.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Text("${source.type.uppercase()} · $count bài", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row {
                    TextButton(onClick = onEdit) { Text("Sửa") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Xóa", color = MaterialTheme.colorScheme.error) }
                }
            }
            Text(source.rootUri, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            if (active) {
                if (total > 0) LinearProgressIndicator(progress = { scanned.toFloat() / total }, modifier = Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Đang quét $scanned/$total · mới $imported · bỏ qua $skipped${if (current.isNotBlank()) " · $current" else ""}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            } else if (work?.state == WorkInfo.State.FAILED) Text("Quét thất bại: ${work.outputData.getString(RemoteSourceScanWorker.KEY_ERROR)}", color = MaterialTheme.colorScheme.error)
            Button(onClick = { TaskControl.setPaused(context, TaskControl.remote(source.id), false); val request = OneTimeWorkRequestBuilder<RemoteSourceScanWorker>().setInputData(workDataOf(RemoteSourceScanWorker.KEY_SOURCE_ID to source.id)).build(); workManager.enqueueUniqueWork(RemoteSourceScanWorker.uniqueName(source.id), ExistingWorkPolicy.REPLACE, request) }, modifier = Modifier.fillMaxWidth()) { Text(if (active) "Khởi động lại quét" else "Quét / cập nhật thư viện") }
            if (active) OutlinedButton(onClick = { workManager.cancelUniqueWork(RemoteSourceScanWorker.uniqueName(source.id)) }, modifier = Modifier.fillMaxWidth()) { Text("Dừng") }
        }
    }
}
