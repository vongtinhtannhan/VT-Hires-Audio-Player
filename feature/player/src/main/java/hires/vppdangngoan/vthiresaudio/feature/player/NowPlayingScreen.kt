package hires.vppdangngoan.vthiresaudio.feature.player

import android.content.res.Configuration
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import hires.vppdangngoan.vthiresaudio.core.common.AppLanguage
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.launchLibraryMutation
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsProviders
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsRequest
import hires.vppdangngoan.vthiresaudio.source.navidrome.OnlineLyricsResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal const val LYRICS_LOOKUP_RETRY_MS = 24L * 60 * 60 * 1000
internal const val TRANSLATION_RETRY_MS = 6L * 60 * 60 * 1000

/** Karaoke timing needs fine-grained positions only while one of these screens is composed. */
@Composable
internal fun HoldFastProgress(controller: PlaybackController) {
    DisposableEffect(controller) {
        controller.acquireFastProgress()
        onDispose { controller.releaseFastProgress() }
    }
}

@Composable
internal fun PlaybackProgressContent(
    controller: PlaybackController,
    content: @Composable (hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackProgress) -> Unit,
) {
    val progress by controller.progress.collectAsStateWithLifecycle()
    content(progress)
}

@Composable
fun NowPlayingScreen(modifier: Modifier = Modifier, onOpenQueue: (() -> Unit)? = null, onDismiss: (() -> Unit)? = null, onOpenCollection: ((String, String) -> Unit)? = null, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val usbPrefs = remember(context) { context.getSharedPreferences(UsbAudioPolicy.PREFS, android.content.Context.MODE_PRIVATE) }
    var usbAudioStatus by remember(context) { mutableStateOf(UsbAudioPolicy.status(context)) }
    var usbFormatStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_FORMAT_STATUS, "").orEmpty()) }
    var usbRouteStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "").orEmpty()) }
    var usbRenderStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_RENDER_STATUS, "").orEmpty()) }
    var usbDirectStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_DIRECT_STATUS, "").orEmpty()) }
    var usbAaudioStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_AAUDIO_STATUS, "").orEmpty()) }
    var usbAaudioPlaybackStatus by remember(context) { mutableStateOf(usbPrefs.getString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, "").orEmpty()) }
    var usbStrictMode by remember(context) { mutableStateOf(usbPrefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)) }
    DisposableEffect(usbPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == UsbAudioPolicy.KEY_HIFI || key == UsbAudioPolicy.KEY_FORMAT_STATUS || key == UsbAudioPolicy.KEY_ROUTE_STATUS || key == UsbAudioPolicy.KEY_RENDER_STATUS || key == UsbAudioPolicy.KEY_DIRECT_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_STATUS || key == UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS || key == UsbAudioPolicy.KEY_STRICT) {
                usbAudioStatus = UsbAudioPolicy.status(context)
                usbFormatStatus = usbPrefs.getString(UsbAudioPolicy.KEY_FORMAT_STATUS, "").orEmpty()
                usbRouteStatus = usbPrefs.getString(UsbAudioPolicy.KEY_ROUTE_STATUS, "").orEmpty()
                usbRenderStatus = usbPrefs.getString(UsbAudioPolicy.KEY_RENDER_STATUS, "").orEmpty()
                usbDirectStatus = usbPrefs.getString(UsbAudioPolicy.KEY_DIRECT_STATUS, "").orEmpty()
                usbAaudioStatus = usbPrefs.getString(UsbAudioPolicy.KEY_AAUDIO_STATUS, "").orEmpty()
                usbAaudioPlaybackStatus = usbPrefs.getString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, "").orEmpty()
                usbStrictMode = usbPrefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)
            }
        }
        usbPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { usbPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val usbCallbackPresentation = remember(usbAaudioPlaybackStatus) { usbCallbackPresentation(usbAaudioPlaybackStatus) }
    val aaudioCallbackActive = usbAaudioPlaybackStatus.startsWith("AAudio PCM beta callback queue")
    val hostActivity = context as? android.app.Activity
    DisposableEffect(hostActivity) {
        // Visual mode must not keep the display awake. Only the fullscreen lyric
        // dialog temporarily owns FLAG_KEEP_SCREEN_ON.
        hostActivity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { hostActivity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    HoldFastProgress(controller)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()

    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val track = rememberCurrentTrack(database, snapshot.currentUri)
    val lyrics = produceState<String?>(null, track?.lyricsId) {
        value = withContext(Dispatchers.IO) { track?.lyricsId?.let { database.lyricsDao().findById(it)?.content } }
    }.value
    var loadedLyrics by remember(track?.id) { mutableStateOf<String?>(null) }
    var savedLyricsOverride by remember(track?.id) { mutableStateOf<String?>(null) }
    var refreshedArtwork by remember(track?.id) { mutableStateOf<ByteArray?>(null) }
    LaunchedEffect(track?.id, track?.artworkId) {
        hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.write {
        val current = track ?: return@write
        if (refreshedArtwork != null) return@write
        refreshedArtwork = withContext(Dispatchers.IO) {
            val currentArt = current.artworkId?.let { database.artworkDao().findById(it) }
            if (hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(currentArt) != null) return@withContext null
            val existingId = current.albumId?.let { database.trackDao().findFirstArtworkId(it, current.albumArtist) }
            val existing = existingId?.let { database.artworkDao().findById(it) }
            val cached = existing?.let { hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(it) }
            if (cached != null && existingId != null) {
                database.trackDao().setArtworkId(current.id, existingId)
                return@withContext cached
            }
            if (!current.uri.startsWith("content://")) return@withContext null
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, Uri.parse(current.uri))
                    val bytes = hires.vppdangngoan.vthiresaudio.core.common.EmbeddedArtworkReader.read(context, Uri.parse(current.uri), retriever.embeddedPicture) ?: return@runCatching null
                    val id = database.artworkDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.save(context, bytes, "image/jpeg"))
                    database.trackDao().setArtworkId(current.id, id)
                    hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(id))
                } finally { retriever.release() }
            }.getOrNull()
        }
        }
    }
    val artworkData = produceState<ByteArray?>(snapshot.artworkData, snapshot.currentUri, track?.artworkId, refreshedArtwork) {
        // Never decode the original embedded image in Compose. Some music files carry
        // covers large enough to terminate 2 GB Android head units with an OOM.
        value = refreshedArtwork ?: withContext(Dispatchers.IO) {
            track?.artworkId?.let {
                ArtworkMemoryCache.get(it) ?: hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(it))?.also { bytes -> ArtworkMemoryCache.put(it, bytes) }
            }
        } ?: snapshot.artworkData
    }.value
    val artwork = rememberDecodedArtwork(artworkData, NOW_PLAYING_ARTWORK_MAX_EDGE)
    var isFavorite by remember(track?.id) { mutableStateOf(track?.isFavorite == true) }
    LaunchedEffect(track?.id, track?.isFavorite) { isFavorite = track?.isFavorite == true }
    val albumTitle = produceState<String?>(null, track?.albumId) { value = withContext(Dispatchers.IO) { track?.albumId?.let { database.trackDao().findAlbumById(it)?.title } } }.value
    val artistName = produceState<String?>(null, track?.artistId, track?.albumArtist, track?.artistName) { value = withContext(Dispatchers.IO) { track?.artistName ?: track?.artistId?.let { database.trackDao().findArtistById(it)?.name } ?: track?.albumArtist } }.value
    val translationEnabled = remember { context.getSharedPreferences("lyrics_preferences", android.content.Context.MODE_PRIVATE).getBoolean("show_translation", true) }
    val translationLanguage = remember { context.getSharedPreferences("lyrics_preferences", android.content.Context.MODE_PRIVATE).getString("language", "vi") ?: "vi" }
    val shownLyrics = lyrics ?: loadedLyrics
    // A translation saved earlier still shows when the language cannot be told.
    val destinationLanguage = remember(shownLyrics, translationLanguage) {
        LyricsLanguage.target(shownLyrics?.let(LyricsLanguage::detect), translationLanguage) ?: translationLanguage
    }
    val translation by remember(track?.uri, destinationLanguage) {
        val uri = track?.uri
        if (uri == null) kotlinx.coroutines.flow.flowOf<String?>(null)
        else database.lyricsTranslationDao().observeForUri(uri, destinationLanguage).map { it?.content }
    }.collectAsStateWithLifecycle(null)
    var generatedTranslation by remember(track?.id) { mutableStateOf<String?>(null) }
    var forcedTranslation by remember(track?.id) { mutableStateOf<String?>(null) }
    val nowPlayingViewModel: NowPlayingViewModel = viewModel()
    var lyricsStatus by nowPlayingViewModel.lyricsStatus
    LaunchedEffect(lyricsStatus) {
        // Keep progress visible while a lookup/translation is still running (busy messages end in "...",
        // in both languages).
        // Completed and failed states are only transient feedback.
        if (lyricsStatus.endsWith("...")) {
            delay(15_000L)
            if (lyricsStatus.endsWith("...")) lyricsStatus = AppLanguage.text(context, "Không thể hoàn tất tác vụ lyric (quá thời gian)", "Lyrics task timed out")
        } else if (lyricsStatus.isNotBlank()) {
            delay(3_000L)
            lyricsStatus = ""
        }
    }
    var showManualLyrics by remember { mutableStateOf(false) }
    var manualQuery by remember(snapshot.currentTitle, snapshot.currentArtist) { mutableStateOf(listOfNotNull(snapshot.currentArtist, snapshot.currentTitle).joinToString(" - ")) }
    var manualResult by remember { mutableStateOf<OnlineLyricsResult?>(null) }
    var manualSearching by remember { mutableStateOf(false) }
    var showCoverEditor by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun forceTranslateCurrentLyrics() {
        val translationTrack = track ?: return
        val sourceLyrics = savedLyricsOverride ?: lyrics ?: loadedLyrics
        if (sourceLyrics.isNullOrBlank()) {
            lyricsStatus = AppLanguage.text(context, "Chưa có lyric để dịch", "No lyrics to translate")
            return
        }
        val sourceLanguage = LyricsLanguage.detect(sourceLyrics)
        val destinationLanguage = LyricsLanguage.target(sourceLanguage, translationLanguage)
        if (sourceLanguage == null || destinationLanguage == null) {
            lyricsStatus = AppLanguage.text(context, "Không nhận ra ngôn ngữ của lời, hoặc lời đã ở ngôn ngữ bạn chọn", "The lyrics' language is unknown, or already the one you chose")
            return
        }
        scope.launch {
            lyricsStatus = AppLanguage.text(context, "Đang ép dịch lại lyric...", "Re-translating lyrics...")
            val translated = OfflineLyricsTranslator().translateLrc(sourceLyrics, sourceLanguage, destinationLanguage)
            translated.onSuccess { value ->
                if (controller.snapshot.value.currentUri == translationTrack.uri) {
                    forcedTranslation = value
                    generatedTranslation = value
                }
                hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) {
                    database.lyricsTranslationDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(translationTrack.id, destinationLanguage, value, System.currentTimeMillis()))
                } }
                lyricsStatus = AppLanguage.text(context, "Đã ép dịch lại và lưu lyric", "Lyrics re-translated and saved")
            }.onFailure { error -> lyricsStatus = AppLanguage.text(context, "Không thể ép dịch lyric: ${error.message ?: "lỗi không xác định"}", "Could not re-translate lyrics: ${error.message ?: "unknown error"}") }
        }
    }
    val coverPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        val coverTrack = track
        if (uri != null && coverTrack != null) scope.launchLibraryMutation {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.readImport(context, uri) }
                val id = withContext(Dispatchers.IO) {
                    val artwork = hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.save(context, bytes, "image/jpeg")
                    val artworkId = database.artworkDao().upsert(artwork)
                    database.trackDao().setArtworkId(coverTrack.id, artworkId)
                    hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(artworkId))
                }
                if (controller.snapshot.value.currentUri == coverTrack.uri) refreshedArtwork = id
                showCoverEditor = false
            }.onFailure { lyricsStatus = AppLanguage.text(context, "Không thể cập nhật cover: ${it.message ?: "lỗi không xác định"}", "Could not update the cover: ${it.message ?: "unknown error"}") }
        }
    }
    val lyricRetryPrefs = remember(context) { context.getSharedPreferences("lyrics_retry_cache", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(track?.id, lyrics, translation, translationEnabled, translationLanguage) {
        // Network lookup and translation run without the library write gate; only the saves take it.
        val retryKey = "lookup_${track?.id ?: snapshot.currentUri.hashCode()}"
        val now = System.currentTimeMillis()
        val lookupAllowed = now - lyricRetryPrefs.getLong(retryKey, 0L) >= LYRICS_LOOKUP_RETRY_MS
        if (lookupAllowed && lyrics.isNullOrBlank() && loadedLyrics.isNullOrBlank() && !snapshot.currentTitle.isNullOrBlank()) {
            lyricsStatus = AppLanguage.text(context, "Đang tìm lyric...", "Searching for lyrics...")
            val result = withTimeoutOrNull(12_000L) {
                withContext(Dispatchers.IO) { LyricsProviders.chain(context).find(LyricsRequest(snapshot.currentUri, snapshot.currentTitle.orEmpty(), snapshot.currentArtist, controller.progress.value.durationMs.takeIf { it > 0 }?.div(1000L)?.toInt()))?.result }
            }
            val content = result?.syncedLyrics ?: result?.plainLyrics
            if (!content.isNullOrBlank()) {
                loadedLyrics = content
                track?.let { current -> hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) { val id = database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = current.uri, content = content, updatedAt = System.currentTimeMillis())); database.trackDao().setLyricsId(current.id, id) } } }
                lyricRetryPrefs.edit().remove(retryKey).apply()
                lyricsStatus = AppLanguage.text(context, "Đã tìm thấy lyric và lưu thành công", "Lyrics found and saved")
            } else {
                lyricRetryPrefs.edit().putLong(retryKey, now).apply()
                lyricsStatus = AppLanguage.text(context, "Không tìm thấy lyric", "No lyrics found")
            }
        }
        val sourceLyrics = lyrics ?: loadedLyrics
        val translationRetryKey = "translation_${track?.id}_${translationLanguage}"
        val translationAllowed = now - lyricRetryPrefs.getLong(translationRetryKey, 0L) >= TRANSLATION_RETRY_MS
        val sourceLanguage = sourceLyrics?.let(LyricsLanguage::detect)
        val destinationLanguage = LyricsLanguage.target(sourceLanguage, translationLanguage)
        if (sourceLanguage != null && destinationLanguage != null && translationAllowed && translationEnabled && !sourceLyrics.isNullOrBlank() && translation.isNullOrBlank() && generatedTranslation.isNullOrBlank()) {
            lyricsStatus = AppLanguage.text(context, "Đang dịch lyric...", "Translating lyrics...")
            OfflineLyricsTranslator().translateLrc(sourceLyrics, sourceLanguage, destinationLanguage).onSuccess { translated ->
                generatedTranslation = translated
                hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) {
                    track?.let { database.lyricsTranslationDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(it.id, destinationLanguage, translated, System.currentTimeMillis())) }
                } }
                lyricRetryPrefs.edit().remove(translationRetryKey).apply()
                lyricsStatus = AppLanguage.text(context, "Đã dịch và lưu lyric", "Lyrics translated and saved")
            }.onFailure {
                lyricRetryPrefs.edit().putLong(translationRetryKey, now).apply()
                lyricsStatus = AppLanguage.text(context, "Chưa thể dịch lyric", "Could not translate lyrics yet")
            }
        }
    }
    val effectiveLyrics = savedLyricsOverride ?: lyrics ?: loadedLyrics
    val effectiveTranslation = forcedTranslation ?: translation ?: generatedTranslation
    // A saved translation is always rendered in Now Playing; this prevents an old
    // preference value from hiding translations that were just generated by ML Kit.
    val showTranslation = translationEnabled || !effectiveTranslation.isNullOrBlank()
    DisposableEffect(ownedController) { onDispose { ownedController?.release() } }

    val progressState = controller.progress.collectAsStateWithLifecycle()
    val lrcLines = remember(effectiveLyrics) { effectiveLyrics?.let { parseLrc(it) } ?: emptyList() }
    val translatedLines = remember(effectiveTranslation) { effectiveTranslation?.let { parseLrc(it) } ?: emptyList() }
    val translationPlainLines = remember(effectiveTranslation) { effectiveTranslation?.lines()?.map { it.trim() }?.filter { it.isNotBlank() && !LyricsParser.isIdTag(it) } ?: emptyList() }
    val activeIndex by remember(lrcLines, progressState) {
        androidx.compose.runtime.derivedStateOf {
            val idx = lrcLines.indexOfLast { it.timeMs <= progressState.value.positionMs }
            if (idx >= 0) idx else 0
        }
    }
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showTrackInfo by remember { mutableStateOf(false) }
    var showMetadataEditor by remember { mutableStateOf(false) }
    var showLyricSync by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showFullscreenLyrics by remember { mutableStateOf(false) }
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val compact = configuration.screenHeightDp <= 700
    val sleep by controller.sleepTimer.collectAsStateWithLifecycle()
    val waveform = rememberWaveform(track)
    fun openQueue() { if (landscape && onOpenQueue != null) onOpenQueue() else showQueue = true }

    val cover: @Composable (Modifier) -> Unit = { coverModifier ->
        val toggle = tr("Hiện hoặc ẩn lời", "Show or hide lyrics")
        AnimatedContent(
            targetState = showLyrics,
            modifier = coverModifier.clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClickLabel = toggle) { showLyrics = !showLyrics },
            transitionSpec = {
                (fadeIn(tween(220, delayMillis = 90)) + scaleIn(initialScale = 0.92f, animationSpec = tween(220, delayMillis = 90))).togetherWith(fadeOut(tween(90)))
            },
            label = "cover",
        ) { lyricsShown ->
            if (lyricsShown) LyricsCard(lrcLines, activeIndex, effectiveLyrics, translatedLines, translationPlainLines, effectiveTranslation.takeIf { showTranslation })
            else NowPlayingCover(artwork, snapshot, artistName, albumTitle, track?.codec, Modifier.fillMaxSize())
        }
    }
    val details: @Composable () -> Unit = {
        NowPlayingTitle(snapshot.currentTitle, artistName ?: snapshot.currentArtist, albumTitle, compact, onOpenCollection)
        QualityBadge(track, snapshot.aac128Requested)
        NowPlayingSeekSection(controller, snapshot.currentUri, waveform)
        NowPlayingTransport(snapshot, controller, compact)
        NowPlayingActions(
            lyricsEnabled = !effectiveLyrics.isNullOrBlank(), queueEnabled = snapshot.queue.isNotEmpty(), sleep = sleep, isFavorite = isFavorite, trackKnown = track != null,
            onLyrics = { if (lrcLines.isNotEmpty()) showFullscreenLyrics = true else showLyrics = !showLyrics },
            onQueue = ::openQueue,
            onSleep = { showSleepTimer = true },
            onFavorite = {
                track?.let { current ->
                    isFavorite = !isFavorite
                    val wanted = isFavorite
                    // Outlives this screen, which a listener may leave right after the tap.
                    nowPlayingViewModel.viewModelScope.launch { database.trackDao().setFavorite(current.id, wanted) }
                }
            },
            onMore = { showMenu = true },
        )
        if (!showLyrics && lrcLines.isNotEmpty()) PlaybackProgressContent(controller) { progress ->
            NowPlayingLyricPreview(
                lyric = lrcLines.getOrNull(activeIndex)?.text,
                translation = if (showTranslation) nearestTranslatedText(translatedLines, lrcLines.getOrNull(activeIndex)?.timeMs ?: 0L, translationPlainLines, activeIndex) else null,
                positionMs = progress.positionMs,
                lineStartMs = lrcLines.getOrNull(activeIndex)?.timeMs,
                lineEndMs = karaokeLineEnd(lrcLines, activeIndex, progress.durationMs),
            )
        }
        if (lyricsStatus.isNotBlank()) Text(lyricsStatus, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
        Text(
            snapshot.errorMessage ?: listOfNotNull(snapshot.sourceLabel, snapshot.transportLabel, snapshot.outputDevice).joinToString(" · "),
            color = if (snapshot.errorMessage != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            maxLines = if (snapshot.errorMessage != null) 3 else 1,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
        )
        if (usbAudioStatus.enabled && usbAudioStatus.connected) UsbPlaybackCard(usbCallbackPresentation, usbAudioStatus.name, usbRouteStatus, usbFormatStatus, usbRenderStatus, aaudioCallbackActive, usbStrictMode)
    }

    if (landscape) {
        Row(modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(.4f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                cover(if (showLyrics) Modifier.fillMaxSize() else Modifier.widthIn(max = 460.dp).aspectRatio(1f))
            }
            Column(Modifier.weight(.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) { details() }
        }
    } else {
        val coverSize = minOf(configuration.screenWidthDp * .82f, configuration.screenHeightDp * .38f, 420f).dp
        Column(
            modifier.pointerInput(Unit) {
                var distance = 0f
                detectVerticalDragGestures(onVerticalDrag = { change, drag -> change.consume(); distance += drag }, onDragEnd = { if (distance > 140f) onDismiss?.invoke(); distance = 0f })
            }.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (configuration.screenWidthDp < 400) 16.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Tablets: the controls stay within reach of one hand span instead of stretching.
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                cover(if (showLyrics) Modifier.fillMaxWidth().height(coverSize) else Modifier.size(coverSize))
                details()
            }
        }
    }

    if (showMenu) NowPlayingMenuSheet(
        title = snapshot.currentTitle, trackKnown = track != null, hasLyrics = !effectiveLyrics.isNullOrBlank(), hasTimedLyrics = lrcLines.isNotEmpty(),
        hasQueue = snapshot.queue.isNotEmpty(), sleepLabel = sleepTimerLabel(sleep), onDismiss = { showMenu = false },
    ) { item ->
        showMenu = false
        when (item) {
            NowPlayingMenuItem.INFO -> showTrackInfo = true
            NowPlayingMenuItem.ADD_TO_PLAYLIST -> showAddToPlaylist = true
            NowPlayingMenuItem.EDIT_DETAILS -> showMetadataEditor = true
            NowPlayingMenuItem.CHANGE_COVER -> showCoverEditor = true
            NowPlayingMenuItem.FULLSCREEN_LYRICS -> showFullscreenLyrics = true
            NowPlayingMenuItem.FIND_LYRICS -> { manualResult = null; showManualLyrics = true }
            NowPlayingMenuItem.SYNC_LYRICS -> showLyricSync = true
            NowPlayingMenuItem.TRANSLATE_LYRICS -> forceTranslateCurrentLyrics()
            NowPlayingMenuItem.SLEEP_TIMER -> showSleepTimer = true
            NowPlayingMenuItem.QUEUE -> openQueue()
        }
    }
    if (showAddToPlaylist) track?.let { AddToPlaylistDialog(listOf(it.id), onDismiss = { showAddToPlaylist = false }) }
    if (showQueue) QueueDialog(
        queue = snapshot.queue,
        currentIndex = snapshot.currentIndex,
        isPlaying = snapshot.isPlaying,
        controller = controller,
        onDismiss = { showQueue = false },
    )

    if (showFullscreenLyrics) {
        PlaybackProgressContent(controller) { progress ->
            FullscreenLyricsDialog(lrcLines, translatedLines, translationPlainLines, activeIndex, progress.positionMs, progress.durationMs, artwork?.asImageBitmap(), snapshot.currentTitle, artistName, "${formatLabel(snapshot.codec)} · ${shortSampleRate(snapshot.sampleRate)} · ${snapshot.bitrate?.let { "${it}k" } ?: "—"} · ${formatBytes(snapshot.fileSize)}") { showFullscreenLyrics = false }
        }
    }
    if (showTrackInfo) TrackInfoDialog(track, albumTitle, artistName, snapshot, onDismiss = { showTrackInfo = false })
    if (showSleepTimer) SleepTimerDialog(controller, onDismiss = { showSleepTimer = false })
    if (showLyricSync && lrcLines.isNotEmpty()) {
        LyricSyncDialog(
            lyrics = effectiveLyrics.orEmpty(),
            onDismiss = { showLyricSync = false },
            onSave = { shifted ->
                scope.launchLibraryMutation {
                    val current = track
                    if (current != null) {
                        withContext(Dispatchers.IO) {
                            val id = database.lyricsDao().upsert(
                                hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(
                                    uri = current.uri,
                                    content = shifted,
                                    updatedAt = System.currentTimeMillis(),
                                )
                            )
                            database.trackDao().setLyricsId(current.id, id)
                        }
                        loadedLyrics = shifted
                        savedLyricsOverride = shifted
                        lyricsStatus = AppLanguage.text(context, "Đã đồng bộ và lưu lyric", "Lyrics synced and saved")
                    }
                    showLyricSync = false
                }
            },
        )
    }
    if (showMetadataEditor && track != null) MetadataEditorDialog(track, database, onDismiss = { showMetadataEditor = false })
    if (showCoverEditor) CoverEditorDialog(
        title = snapshot.currentTitle.orEmpty(), artist = artistName ?: snapshot.currentArtist.orEmpty(),
        onSearch = {
            val q = Uri.encode("${artistName ?: snapshot.currentArtist.orEmpty()} ${snapshot.currentTitle.orEmpty()} album cover")
            context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?tbm=isch&q=$q")))
        }, onPick = { coverPicker.launch("image/*") }, onDismiss = { showCoverEditor = false },
    )
    if (showManualLyrics) {
        AlertDialog(onDismissRequest = { showManualLyrics = false }, title = { Text(tr("Tìm lời khác", "Find other lyrics")) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(manualQuery, { manualQuery = it }, label = { Text(tr("Nghệ sĩ - Tên bài hát", "Artist - Title")) }, singleLine = true)
                Button(onClick = { scope.launch { manualSearching = true; try { manualResult = null; lyricsStatus = AppLanguage.text(context, "Đang tìm lyric thủ công...", "Searching for lyrics..."); val parts = manualQuery.split(" - ", limit = 2); val artist = parts.getOrNull(0)?.trim()?.takeIf { parts.size > 1 && it.isNotBlank() }; val title = (if (parts.size > 1) parts[1] else parts[0]).trim(); manualResult = withContext(Dispatchers.IO) { LyricsProviders.chain(context).find(LyricsRequest(null, title, artist))?.result }; lyricsStatus = if (manualResult == null) AppLanguage.text(context, "Không tìm thấy lyric. Hãy nhập theo dạng Nghệ sĩ - Tên bài hát.", "No lyrics found. Try the form Artist - Title.") else AppLanguage.text(context, "Đã tìm thấy lyric, hãy chọn để lưu", "Lyrics found, choose them to save") } finally { manualSearching = false } } }, enabled = manualQuery.isNotBlank() && !manualSearching) { Text(if (manualSearching) tr("Đang tìm...", "Searching...") else tr("Tìm kiếm", "Search")) }
                manualResult?.let { result ->
                    Text(if (!result.syncedLyrics.isNullOrBlank()) tr("Đã tìm thấy lời có mốc thời gian", "Found time-synced lyrics") else tr("Đã tìm thấy lời không có mốc thời gian", "Found lyrics without timing"))
                    Text((result.syncedLyrics ?: result.plainLyrics).orEmpty().take(700), maxLines = 10, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { scope.launchLibraryMutation { val content = result.syncedLyrics ?: result.plainLyrics.orEmpty(); if (content.isBlank()) { lyricsStatus = AppLanguage.text(context, "Lyric rỗng, không thể lưu", "Lyrics are empty, nothing to save") } else { loadedLyrics = content; withContext(Dispatchers.IO) { snapshot.currentUri?.let { uri -> database.trackDao().findByUri(uri)?.let { current -> val id = database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = uri, content = content, updatedAt = System.currentTimeMillis())); database.trackDao().setLyricsId(current.id, id) } } }; lyricsStatus = AppLanguage.text(context, "Đã tải lyric thủ công", "Lyrics saved"); showManualLyrics = false } } }) { Text(tr("Dùng lời này", "Use these lyrics")) }
                }
            }
        }, confirmButton = { TextButton(onClick = { showManualLyrics = false }) { Text(tr("Đóng", "Close")) } })
    }
}

/** All lines, following the song, in place of the cover; plain text when the lyrics have no times. */
@Composable
private fun LyricsCard(lines: List<LrcLine>, activeIndex: Int, plain: String?, translatedLines: List<LrcLine>, translationPlainLines: List<String>, translation: String?) {
    val scheme = MaterialTheme.colorScheme
    Card(Modifier.fillMaxSize(), shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh)) {
        if (lines.isEmpty()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text(plain?.takeIf { it.isNotBlank() } ?: tr("Bài này chưa có lời", "No lyrics for this song"), color = scheme.onSurface)
                if (!translation.isNullOrBlank()) {
                    Text(translation, Modifier.padding(top = 10.dp), color = scheme.tertiary)
                    GoogleTranslateAttribution(Modifier.padding(top = 6.dp))
                }
            }
            return@Card
        }
        val listState = rememberLazyListState(activeIndex)
        LaunchedEffect(activeIndex) { listState.animateScrollToItem(activeIndex) }
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), listState, contentPadding = PaddingValues(vertical = 120.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            items(lines.size) { index ->
                val line = lines[index]
                val alpha = if (index == activeIndex) 1f else .5f
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(line.text, style = if (index == activeIndex) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge, color = scheme.onSurface.copy(alpha = alpha), textAlign = TextAlign.Center)
                    val translated = if (translation == null) null else nearestTranslatedText(translatedLines, line.timeMs, translationPlainLines, index)
                    if (!translated.isNullOrBlank()) Text(translated, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.tertiary.copy(alpha = alpha), textAlign = TextAlign.Center)
                }
            }
        }
        if (translation != null) GoogleTranslateAttribution(Modifier.padding(vertical = 6.dp))
        }
    }
}

@Composable
private fun UsbPlaybackCard(presentation: UsbCallbackPresentation, device: String?, route: String, format: String, render: String, native: Boolean, strict: Boolean) {
    val context = LocalContext.current
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = presentation.containerColor.copy(alpha = 0.20f))) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            @Composable fun line(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val strictText = "Strict " + if (strict) tr("bật", "on") else tr("tắt", "off")
            Text("USB DAC/AMP · ${presentation.shortText}", style = MaterialTheme.typography.labelLarge, color = presentation.containerColor)
            Text(presentation.detail.ifBlank { UsbAudioPolicy.playbackVerification(context).title }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
            line("${tr("Thiết bị", "Device")}: $device · ${tr("Đường ra", "Route")}: ${route.ifBlank { tr("đang chờ xác minh", "waiting to be verified") }}")
            if (native) line("${tr("Đường phát", "Path")}: AAudio PCM native · $strictText")
            else {
                line("${tr("Nguồn", "Source")}: ${format.ifBlank { tr("đang đọc định dạng", "reading format") }}")
                line("AudioTrack: ${render.ifBlank { tr("chờ khởi tạo", "not started") }} · $strictText")
            }
        }
    }
}
