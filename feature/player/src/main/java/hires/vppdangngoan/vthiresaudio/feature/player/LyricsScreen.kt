package hires.vppdangngoan.vthiresaudio.feature.player

import hires.vppdangngoan.vthiresaudio.core.common.AppLanguage
import hires.vppdangngoan.vthiresaudio.core.database.launchLibraryMutation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.launch
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsProviders
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsRequest
import androidx.compose.material3.Switch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp

@Composable
fun LyricsScreen(modifier: Modifier = Modifier, playbackController: PlaybackController? = null) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    HoldFastProgress(controller)
    androidx.compose.runtime.DisposableEffect(ownedController) { onDispose { ownedController?.release() } }
    val progress by controller.progress.collectAsStateWithLifecycle()
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    androidx.compose.runtime.key(snapshot.currentUri) { LyricsEditor(modifier, controller, snapshot, progress) }
}

@Composable
private fun LyricsEditor(modifier: Modifier, controller: PlaybackController,
    snapshot: hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackSnapshot,
    progress: hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackProgress) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUri = snapshot.currentUri
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    var source by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    val offsetPrefs = remember { context.getSharedPreferences("lyrics_offsets", android.content.Context.MODE_PRIVATE) }
    val lyricsPrefs = remember { context.getSharedPreferences("lyrics_preferences", android.content.Context.MODE_PRIVATE) }
    var language by remember { mutableStateOf(lyricsPrefs.getString("language", "vi") ?: "vi") }
    var showTranslation by remember { mutableStateOf(lyricsPrefs.getBoolean("show_translation", true)) }
    var onlineStatus by remember { mutableStateOf("") }
    var onlineFormat by remember { mutableStateOf("") }
    var translateStatus by remember { mutableStateOf("") }
    var offset by remember(currentUri) { mutableLongStateOf(currentUri?.let { offsetPrefs.getLong(it, 0L) } ?: 0L) }
    val storedLyrics by remember(currentUri) {
        currentUri?.let { database.lyricsDao().observeContent(it) } ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(null)
    val storedTranslation by remember(currentUri, language) {
        currentUri?.let { database.lyricsTranslationDao().observeForUri(it, language) } ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(null)
    LaunchedEffect(storedLyrics) { source = storedLyrics.orEmpty() }
    LaunchedEffect(storedTranslation) { translation = storedTranslation?.content.orEmpty() }
    val lines = remember(source, offset) { LyricsParser.parse(source, offset) }
    val translatedLines = remember(translation, offset) { LyricsParser.parse(translation, offset) }
    val current = LyricsParser.currentLine(lines, progress.positionMs)
    val translatedCurrent = LyricsParser.currentLine(translatedLines, progress.positionMs)
    fun findOnline() {
        // A lookup only reads; it must not hold the library write gate while on the network.
        scope.launch {
            onlineStatus = "Searching..."
            val lookup = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                LyricsProviders.chain(context).find(LyricsRequest(currentUri, snapshot.currentTitle.orEmpty(), snapshot.currentArtist, progress.durationMs.takeIf { it > 0 }?.div(1000L)?.toInt()))
            }
            val result = lookup?.result
            if (result == null) onlineStatus = AppLanguage.text(context, "Không tìm thấy lời", "No lyrics found")
            else {
                val synced = !result.syncedLyrics.isNullOrBlank()
                source = result.syncedLyrics ?: result.plainLyrics.orEmpty()
                onlineFormat = if (synced) "synced LRC" else "plain text"
                onlineStatus = AppLanguage.text(context, "Đã tìm thấy lời ($onlineFormat, ${lookup?.providerId}). Xem lại trước khi lưu", "Lyrics found ($onlineFormat, ${lookup?.providerId}) — review before saving")
            }
        }
    }
    fun translateNow() {
        val requestedSource = source
        val requestedLanguage = language
        val sourceLanguage = LyricsLanguage.detect(requestedSource)
        if (sourceLanguage == null) {
            translateStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không nhận ra ngôn ngữ của lời", "The lyrics' language could not be recognised")
            return
        }
        scope.launch {
            translateStatus = AppLanguage.text(context, "Đang tải mô hình ngoại tuyến và dịch...", "Downloading offline model and translating...")
            val result = OfflineLyricsTranslator().translateLrc(requestedSource, sourceLanguage, requestedLanguage)
            result.onSuccess {
                translation = it
                currentUri?.let { uri ->
                    hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val database = MusicDatabaseProvider.get(context)
                        database.trackDao().findByUri(uri)?.let { track ->
                            database.lyricsTranslationDao().upsert(
                                hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(
                                    trackId = track.id,
                                    language = requestedLanguage,
                                    content = it,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    } }
                }
                translateStatus = AppLanguage.text(context, "Đã dịch và lưu để dùng ngoại tuyến.", "Translated and saved for offline use.")
            }
                .onFailure { translateStatus = AppLanguage.text(context, "Không dịch được: ${it.message ?: "lỗi không xác định"}", "Translation failed: ${it.message ?: "unknown error"}") }
        }
    }
    fun saveOriginal() {
        val savedSource = source
        scope.launchLibraryMutation {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                currentUri?.let { uri ->
                    val database = MusicDatabaseProvider.get(context)
                    val id = database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = uri, content = savedSource, updatedAt = System.currentTimeMillis()))
                    database.trackDao().findByUri(uri)?.let { database.trackDao().setLyricsId(it.id, id) }
                }
            }
        }
    }
    fun deleteLyrics() {
        source = ""
        scope.launchLibraryMutation {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                currentUri?.let { uri ->
                    val database = MusicDatabaseProvider.get(context)
                    database.trackDao().findByUri(uri)?.let { track -> track.lyricsId?.let { database.lyricsDao().deleteById(it) }; database.trackDao().setLyricsId(track.id, null) }
                }
            }
        }
    }
    fun saveTranslation() {
        val savedTranslation = translation
        val savedLanguage = language
        scope.launchLibraryMutation { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            currentUri?.let { uri -> MusicDatabaseProvider.get(context).trackDao().findByUri(uri)?.let { track -> MusicDatabaseProvider.get(context).lyricsTranslationDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(track.id, savedLanguage, savedTranslation, System.currentTimeMillis())) } }
        } }
    }

    val scheme = MaterialTheme.colorScheme
    val fieldShape = RoundedCornerShape(16.dp)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column {
                Text(tr("LỜI BÀI HÁT", "LYRICS"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = scheme.primary)
                Text(snapshot.currentTitle ?: tr("Chưa phát bài nào", "No track playing"), style = MaterialTheme.typography.headlineLarge, color = scheme.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                snapshot.currentArtist?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) }
            }
        }
        item {
            LyricsCard("Source") {
                Button(onClick = ::findOnline, enabled = !snapshot.currentTitle.isNullOrBlank(), shape = CircleShape, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr("Tìm lời trên mạng", "Find online lyrics")) }
                if (onlineStatus.isNotBlank()) StatusText(onlineStatus)
                OutlinedTextField(source, { source = it }, label = { Text(tr("Dán lời LRC", "Paste LRC lyrics")) }, shape = fieldShape, modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp))
            }
        }
        item {
            LyricsCard("Translation") {
                OutlinedTextField(language, { language = it; lyricsPrefs.edit().putString("language", it).apply() }, label = { Text(tr("Ngôn ngữ dịch", "Translation language")) }, singleLine = true, shape = fieldShape, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(translation, { translation = it }, label = { Text(tr("Bản dịch", "Translation")) }, shape = fieldShape, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 200.dp))
                if (translation.isNotBlank()) GoogleTranslateAttribution()
                FilledTonalButton(onClick = ::translateNow, enabled = source.isNotBlank() && language.isNotBlank(), shape = CircleShape, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr("Dịch bằng Google (ngoại tuyến)", "Translate with Google (offline)")) }
                if (translateStatus.isNotBlank()) StatusText(translateStatus)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Hiện bản dịch", "Show translation"), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
                    Switch(checked = showTranslation, onCheckedChange = { showTranslation = it; lyricsPrefs.edit().putBoolean("show_translation", it).apply() })
                }
            }
        }
        item {
            LyricsCard("Sync & save") {
                OutlinedTextField(offset.toString(), {
                    offset = it.toLongOrNull() ?: 0L
                    currentUri?.let { uri -> offsetPrefs.edit().putLong(uri, offset).apply() }
                }, label = { Text(tr("Độ lệch (ms)", "Offset (ms)")) }, singleLine = true, shape = fieldShape, modifier = Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = ::saveOriginal, enabled = currentUri != null, shape = CircleShape, modifier = Modifier.weight(1f)) { Text(tr("Lưu lời gốc", "Save original"), maxLines = 1) }
                    FilledTonalButton(onClick = ::saveTranslation, enabled = currentUri != null, shape = CircleShape, modifier = Modifier.weight(1f)) { Text(tr("Lưu bản dịch", "Save translation"), maxLines = 1) }
                }
                OutlinedButton(onClick = ::deleteLyrics, shape = CircleShape, colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error), border = BorderStroke(1.dp, scheme.error.copy(alpha = .5f)), modifier = Modifier.fillMaxWidth()) { Text(tr("Xóa lời", "Delete lyrics")) }
            }
        }
        if (lines.isNotEmpty()) item {
            Text(tr("XEM TRƯỚC", "PREVIEW"), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp), color = scheme.primary, modifier = Modifier.padding(top = 4.dp))
        }
        items(lines) { line ->
            val active = line == current
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (active) scheme.primary.copy(alpha = .14f) else Color.Transparent)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(line.text, style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge, color = if (active) scheme.primary else scheme.onSurfaceVariant)
                if (showTranslation && active && translatedCurrent != null) Text(translatedCurrent.text, style = MaterialTheme.typography.bodyMedium, color = scheme.tertiary)
            }
        }
    }
}

@Composable
private fun LyricsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        content()
    }
}

@Composable
private fun StatusText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
