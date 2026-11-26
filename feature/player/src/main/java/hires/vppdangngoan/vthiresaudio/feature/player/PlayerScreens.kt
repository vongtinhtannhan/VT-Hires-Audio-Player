package hires.vppdangngoan.vthiresaudio.feature.player
import android.media.MediaMetadataRetriever
import android.net.Uri
import hires.vppdangngoan.vthiresaudio.core.database.launchLibraryMutation
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures


import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import android.util.LruCache
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FastForward
import androidx.compose.material.icons.outlined.FastRewind
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.produceState
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsProviders
import hires.vppdangngoan.vthiresaudio.source.navidrome.LyricsRequest
import hires.vppdangngoan.vthiresaudio.source.navidrome.OnlineLyricsResult
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowCompat
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.QueueEntry
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.UsbAudioPolicy
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import hires.vppdangngoan.vthiresaudio.feature.player.R
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.toArgb

private data class UsbCallbackPresentation(
    val shortText: String,
    val detail: String,
    val containerColor: Color,
)

private fun usbCallbackPresentation(status: String): UsbCallbackPresentation {
    val profile = Regex("(?:nguồn )?(\\d+) Hz · (\\d+) ch").find(status)
    val profileLabel = profile?.let {
        val khz = it.groupValues[1].toIntOrNull()?.let { rate ->
            if (rate % 1000 == 0) "${rate / 1000} kHz" else "${rate / 1000.0} kHz"
        } ?: it.groupValues[1]
        "$khz · ${it.groupValues[2]} ch"
    }
    return when {
        status.startsWith("AAudio PCM beta callback queue") && status.contains("underrun 0") ->
            UsbCallbackPresentation(
                shortText = "AAudio PCM · ${profileLabel ?: "đang chạy"} · ổn định",
                detail = "Callback PCM đang phát · không thiếu dữ liệu (underrun 0)",
                containerColor = Color(0xFF17853D),
            )
        status.startsWith("AAudio PCM beta callback queue") -> UsbCallbackPresentation(
            shortText = "AAudio PCM · ${profileLabel ?: "đang chạy"}",
            detail = status,
            containerColor = Color(0xFF9A6700),
        )
        status.contains("fallback", ignoreCase = true) || status.contains("lỗi", ignoreCase = true) -> UsbCallbackPresentation(
            shortText = "AAudio fallback Media3",
            detail = status,
            containerColor = Color(0xFFB3261E),
        )
        else -> UsbCallbackPresentation(
            shortText = "AAudio đang chờ cấu hình",
            detail = status,
            containerColor = Color(0xFF9A6700),
        )
    }
}

fun Modifier.neumorphism(
    isDarkTheme: Boolean,
    cornerRadius: androidx.compose.ui.unit.Dp = 12.dp,
    blurRadius: androidx.compose.ui.unit.Dp = 8.dp,
    offsetX: androidx.compose.ui.unit.Dp = 4.dp,
    offsetY: androidx.compose.ui.unit.Dp = 4.dp
) = composed {
    // Avoid blurred software shadows on the Mali RenderThread. The cover,
    // lyric and color animations remain active in visual mode.
    this
}

@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, onOpenQueue: (() -> Unit)? = null, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    val database = remember(context) { MusicDatabaseProvider.get(context) }
    val track = rememberCurrentTrack(database, snapshot.currentUri)
    val artworkBytes = produceState<ByteArray?>(null, snapshot.currentUri, track?.artworkId, snapshot.artworkData) {
        value = withContext(Dispatchers.IO) {
                track?.artworkId?.let { ArtworkMemoryCache.get(it) ?: hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(database.artworkDao().findById(it))?.also { bytes -> ArtworkMemoryCache.put(it, bytes) } }
        } ?: snapshot.artworkData?.takeIf { it.size <= hires.vppdangngoan.vthiresaudio.core.common.BoundedArtworkDecoder.MAX_UI_BYTES }
    }.value
    val artworkBitmap = rememberDecodedArtwork(artworkBytes, MINI_ARTWORK_MAX_EDGE)
    val artwork = remember(artworkBitmap) { artworkBitmap?.asImageBitmap() }
    DisposableEffect(ownedController) { onDispose { ownedController?.release() } }

    val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
    val isPlaying = snapshot.isPlaying
    val currentRotation = rememberCoverRotation(isPlaying && visualMode)
    val scheme = MaterialTheme.colorScheme
    val miniShape = RoundedCornerShape(24.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .shadow(14.dp, miniShape, ambientColor = scheme.primary.copy(alpha = .22f), spotColor = scheme.primary.copy(alpha = .32f))
            .clip(miniShape)
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .14f), Color.White.copy(alpha = .03f))), miniShape)
            .clickable(enabled = onClick != null) { onClick?.invoke() },
        color = scheme.surfaceContainerHigh,
    ) {
        Box {
            // Accent wash bleeding in from the artwork side gives the bar its sheen.
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(scheme.primary.copy(alpha = .20f), scheme.tertiary.copy(alpha = .06f), Color.Transparent))))
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(56.dp).then(if (visualMode) Modifier.clip(androidx.compose.foundation.shape.CircleShape).graphicsLayer { rotationZ = currentRotation?.value ?: 0f } else Modifier.clip(RoundedCornerShape(14.dp))).background(scheme.primary.copy(alpha = .25f)), contentAlignment = Alignment.Center) {
                    if (artwork != null) {
                        androidx.compose.foundation.Image(artwork, contentDescription = "Album artwork", modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        if (visualMode) {
                            Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(scheme.surfaceContainerHigh))
                            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color.White.copy(alpha=0.2f), Color.Transparent, Color.White.copy(alpha=0.2f), Color.Transparent, Color.White.copy(alpha=0.2f)))))
                        }
                    } else {
                        FallbackCover(Modifier.fillMaxSize(), snapshot.currentTitle, snapshot.currentArtist, null, snapshot.codec, compact = true)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(snapshot.currentTitle ?: "Nothing playing", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(snapshot.errorMessage ?: listOfNotNull(snapshot.sourceLabel, snapshot.transportLabel).joinToString(" · ").ifBlank { snapshot.currentArtist.orEmpty() }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = if (snapshot.errorMessage != null) scheme.error else scheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MiniPlayerProgressText(controller)
                        Text(if (snapshot.aac128Requested) "AAC · 128 kbps" else "${formatLabel(snapshot.codec)} · ${shortSampleRate(snapshot.sampleRate)} · ${snapshot.bitDepth?.let { "${it}bit" } ?: "—"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, color = scheme.primary, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(scheme.primary.copy(alpha = .12f)).padding(horizontal = 5.dp, vertical = 1.dp))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = controller::previous, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.FastRewind, "Previous", tint = scheme.onSurface) }
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary)))
                            .clickable(enabled = snapshot.currentIndex >= 0) { if (snapshot.isPlaying) controller.pause() else controller.play() },
                        contentAlignment = Alignment.Center,
                    ) { Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Play or pause", tint = scheme.onPrimary, modifier = Modifier.size(26.dp)) }
                    IconButton(onClick = controller::next, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.FastForward, "Next", tint = scheme.onSurface) }
                    IconButton(onClick = { onOpenQueue?.invoke() }, enabled = onOpenQueue != null && snapshot.queue.isNotEmpty(), modifier = Modifier.size(40.dp)) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = scheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
fun MiniPlayerProgressText(controller: PlaybackController) {
    val text by remember(controller) {
        controller.progress.map { "${formatTime(it.positionMs)} / ${formatTime(it.durationMs)}" }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle("0:00 / 0:00")
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Karaoke timing needs fine-grained positions only while one of these screens is composed. */
@Composable
internal fun HoldFastProgress(controller: PlaybackController) {
    DisposableEffect(controller) {
        controller.acquireFastProgress()
        onDispose { controller.releaseFastProgress() }
    }
}

@Composable
private fun PlaybackProgressContent(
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
    val usbNowPlayingStatus = if (usbAudioStatus.enabled && usbAudioStatus.connected) {
        listOf(usbCallbackPresentation.shortText, usbRouteStatus, usbFormatStatus).filter(String::isNotBlank).joinToString(" · ")
    } else null
    val hostActivity = context as? android.app.Activity
    DisposableEffect(hostActivity) {
        // Visual mode must not keep the display awake. Only the fullscreen lyric
        // dialog temporarily owns FLAG_KEEP_SCREEN_ON.
        hostActivity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { hostActivity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val isDarkTheme = isSystemInDarkTheme()
    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val artistAlbumColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.82f)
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
    val destinationLanguage = if (detectLyricsLanguage(lyrics ?: loadedLyrics.orEmpty()) == "vi") "en" else translationLanguage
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
            if (lyricsStatus.endsWith("...")) lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không thể hoàn tất tác vụ lyric (quá thời gian)", "Lyrics task timed out")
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
            lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Chưa có lyric để dịch", "No lyrics to translate")
            return
        }
        scope.launch {
            lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đang ép dịch lại lyric...", "Re-translating lyrics...")
            val sourceLanguage = detectLyricsLanguage(sourceLyrics)
            val destinationLanguage = if (sourceLanguage == "vi") "en" else translationLanguage
            val translated = OfflineLyricsTranslator().translateLrc(sourceLyrics, sourceLanguage, destinationLanguage)
            translated.onSuccess { value ->
                if (controller.snapshot.value.currentUri == translationTrack.uri) {
                    forcedTranslation = value
                    generatedTranslation = value
                }
                hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) {
                    database.lyricsTranslationDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(translationTrack.id, destinationLanguage, value, System.currentTimeMillis()))
                } }
                lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã ép dịch lại và lưu lyric", "Lyrics re-translated and saved")
            }.onFailure { error -> lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không thể ép dịch lyric: ${error.message ?: "lỗi không xác định"}", "Could not re-translate lyrics: ${error.message ?: "unknown error"}") }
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
            }.onFailure { lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không thể cập nhật cover: ${it.message ?: "lỗi không xác định"}", "Could not update the cover: ${it.message ?: "unknown error"}") }
        }
    }
    val lyricRetryPrefs = remember(context) { context.getSharedPreferences("lyrics_retry_cache", android.content.Context.MODE_PRIVATE) }
    LaunchedEffect(track?.id, lyrics, translation, translationEnabled, translationLanguage) {
        // Network lookup and translation run without the library write gate; only the saves take it.
        val retryKey = "lookup_${track?.id ?: snapshot.currentUri.hashCode()}"
        val now = System.currentTimeMillis()
        val lookupAllowed = now - lyricRetryPrefs.getLong(retryKey, 0L) >= LYRICS_LOOKUP_RETRY_MS
        if (lookupAllowed && lyrics.isNullOrBlank() && loadedLyrics.isNullOrBlank() && !snapshot.currentTitle.isNullOrBlank()) {
            lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đang tìm lyric...", "Searching for lyrics...")
            val result = withTimeoutOrNull(12_000L) {
                withContext(Dispatchers.IO) { LyricsProviders.chain(context).find(LyricsRequest(snapshot.currentUri, snapshot.currentTitle.orEmpty(), snapshot.currentArtist, controller.progress.value.durationMs.takeIf { it > 0 }?.div(1000L)?.toInt()))?.result }
            }
            val content = result?.syncedLyrics ?: result?.plainLyrics
            if (!content.isNullOrBlank()) {
                loadedLyrics = content
                track?.let { current -> hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) { val id = database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = current.uri, content = content, updatedAt = System.currentTimeMillis())); database.trackDao().setLyricsId(current.id, id) } } }
                lyricRetryPrefs.edit().remove(retryKey).apply()
                lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã tìm thấy lyric và lưu thành công", "Lyrics found and saved")
            } else {
                lyricRetryPrefs.edit().putLong(retryKey, now).apply()
                lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không tìm thấy lyric", "No lyrics found")
            }
        }
        val sourceLyrics = lyrics ?: loadedLyrics
        val translationRetryKey = "translation_${track?.id}_${translationLanguage}"
        val translationAllowed = now - lyricRetryPrefs.getLong(translationRetryKey, 0L) >= TRANSLATION_RETRY_MS
        if (translationAllowed && translationEnabled && !sourceLyrics.isNullOrBlank() && translation.isNullOrBlank() && generatedTranslation.isNullOrBlank()) {
            lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đang dịch lyric...", "Translating lyrics...")
            val sourceLanguage = detectLyricsLanguage(sourceLyrics)
            val destinationLanguage = if (sourceLanguage == "vi") "en" else translationLanguage
            OfflineLyricsTranslator().translateLrc(sourceLyrics, sourceLanguage, destinationLanguage).onSuccess { translated ->
                generatedTranslation = translated
                hires.vppdangngoan.vthiresaudio.core.database.LibraryMutationGate.writeUnlessMaintaining { withContext(Dispatchers.IO) {
                    track?.let { database.lyricsTranslationDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsTranslationEntity(it.id, destinationLanguage, translated, System.currentTimeMillis())) }
                } }
                lyricRetryPrefs.edit().remove(translationRetryKey).apply()
                lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã dịch và lưu lyric", "Lyrics translated and saved")
            }.onFailure {
                lyricRetryPrefs.edit().putLong(translationRetryKey, now).apply()
                lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Chưa thể dịch lyric", "Could not translate lyrics yet")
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
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.runtime.LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && lrcLines.isNotEmpty()) {
            listState.animateScrollToItem(activeIndex)
        }
    }
    var showLyrics by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    val waveformSeeking by nowPlayingViewModel.waveformSeeking.collectAsState()
    val waveformPreviewPosition by nowPlayingViewModel.waveformPreviewPosition.collectAsState()
    var showTrackInfo by remember { mutableStateOf(false) }
    var showMetadataEditor by remember { mutableStateOf(false) }
    var showLyricSync by remember { mutableStateOf(false) }
    var showSleepTimer by remember { mutableStateOf(false) }
    var showFullscreenLyrics by remember { mutableStateOf(false) }
    if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
        LandscapeNowPlaying(
            modifier = modifier,
            snapshot = snapshot,
            artwork = artwork,
            track = track,
            artistName = artistName,
            albumTitle = albumTitle,
            controller = controller,
            onDismiss = onDismiss,
            onOpenQueue = onOpenQueue,
            onOpenCollection = onOpenCollection,
            currentLyric = lrcLines.getOrNull(activeIndex)?.text,
            translatedLyric = nearestTranslatedText(translatedLines, lrcLines.getOrNull(activeIndex)?.timeMs ?: 0L, translationPlainLines, activeIndex),
            onOpenFullscreenLyrics = { showFullscreenLyrics = true },
            lines = lrcLines,
            activeIndex = activeIndex,
            usbNowPlayingStatus = usbNowPlayingStatus,
            menuContent = { closeMenu ->
                DropdownMenuItem(text = { Text("Thông tin ca khúc") }, onClick = { closeMenu(); showTrackInfo = true })
                DropdownMenuItem(text = { Text("Thêm vào danh sách phát") }, onClick = { showMenu = false; showAddToPlaylist = true }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.QueueMusic, null) })
                    DropdownMenuItem(text = { Text("Sửa metadata / cover") }, onClick = { closeMenu(); showCoverEditor = true })
                DropdownMenuItem(text = { Text("Sửa thông tin metadata") }, onClick = { closeMenu(); showMetadataEditor = true })
                DropdownMenuItem(text = { Text("Ép dịch lại lyric hiện tại") }, onClick = { closeMenu(); forceTranslateCurrentLyrics() }, enabled = !effectiveLyrics.isNullOrBlank())
                DropdownMenuItem(text = { Text("Tìm lyric thủ công") }, onClick = { closeMenu(); manualResult = null; showManualLyrics = true })
                DropdownMenuItem(text = { Text("Đồng bộ lyric (± giây)") }, onClick = { closeMenu(); showLyricSync = true }, enabled = lrcLines.isNotEmpty())
                DropdownMenuItem(text = { Text("Phát lyric toàn màn hình") }, onClick = { closeMenu(); showFullscreenLyrics = true }, enabled = lrcLines.isNotEmpty())
                DropdownMenuItem(text = { Text("Sleep timer") }, onClick = { closeMenu(); showSleepTimer = true })
            }
        )
    } else {

    val configuration = LocalConfiguration.current
    val portraitHeight = configuration.screenHeightDp
    val portraitWidth = configuration.screenWidthDp
    val compactPortrait = portraitHeight <= 700
    val coverSize = when {
        portraitWidth < 360 -> 232.dp
        compactPortrait -> 260.dp
        portraitWidth >= 600 -> 320.dp
        else -> 292.dp
    }
    val coverSlotHeight = coverSize + if (compactPortrait) 8.dp else 20.dp
    val transportButtonSize = if (compactPortrait) 62.dp else 76.dp
    val playButtonSize = if (compactPortrait) 72.dp else 84.dp

    Column(
        modifier.pointerInput(Unit) {
            var distance = 0f
            detectVerticalDragGestures(onVerticalDrag = { change, drag -> change.consume(); distance += drag }, onDragEnd = { if (distance > 140f) onDismiss?.invoke(); distance = 0f })
        }.verticalScroll(rememberScrollState())
            .fillMaxSize()
            .padding(horizontal = if (portraitWidth < 400) 16.dp else 20.dp, vertical = 0.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactPortrait) 6.dp else 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(if (compactPortrait) 4.dp else 8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(coverSlotHeight)
                // Pull the artwork closer to the top action bar/status area.
                // The box keeps its height so the metadata below does not jump.
                .offset(y = (-12).dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { showLyrics = !showLyrics }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = showLyrics,
                transitionSpec = {
                    (fadeIn(animationSpec = tween(220, delayMillis = 90)) +
                            scaleIn(initialScale = 0.92f, animationSpec = tween(220, delayMillis = 90)))
                        .togetherWith(fadeOut(animationSpec = tween(90)))
                }
            ) { isLyricsShowing ->
                if (isLyricsShowing) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = .12f)),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (lrcLines.isNotEmpty()) {
                            androidx.compose.foundation.lazy.LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 140.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                items(lrcLines.size) { index ->
                                    val line = lrcLines[index]
                                    val isActive = index == activeIndex
                                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp)) {
                                        Text(line.text, style = if (isActive) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge, color = if (isActive) Color.White else Color.White.copy(alpha = 0.5f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                        if (showTranslation) {
                                            val translated = translatedLines.minByOrNull { kotlin.math.abs(it.timeMs - line.timeMs) }?.text
                                                ?: translationPlainLines.getOrNull(index)
                                            if (!translated.isNullOrBlank()) Text(translated, style = MaterialTheme.typography.bodyMedium, color = if (isActive) LyricTranslationColor else Color.White.copy(alpha = 0.38f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 3.dp))
                                        }
                                    }
                                }
                            }
                        } else {
                            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                                Text(lyrics ?: "No synced lyrics", modifier = Modifier.padding(14.dp), color = Color.White.copy(alpha = .9f))
                                if (showTranslation && !effectiveTranslation.isNullOrBlank()) {
                                    Text(effectiveTranslation.orEmpty(), modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = LyricTranslationColor)
                                }
                            }
                        }
                    }
                } else {
                    val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
                    val isPlaying = snapshot.isPlaying
                    val currentRotation = rememberCoverRotation(isPlaying && visualMode)

                    Box(
                        modifier = Modifier
                            .size(coverSize)
                            .then(
                                if (visualMode) Modifier.clip(androidx.compose.foundation.shape.CircleShape).graphicsLayer { rotationZ = currentRotation?.value ?: 0f; shadowElevation = 0f }
                                else Modifier.shadow(20.dp, RoundedCornerShape(24.dp), spotColor = Color.Black.copy(alpha = .55f)).clip(RoundedCornerShape(24.dp))
                            )
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        if (artwork != null) {
                            androidx.compose.foundation.Image(
                                artwork.asImageBitmap(),
                                contentDescription = "Album artwork",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                            )
                            if (visualMode) {
                                Box(Modifier.size(70.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha=0.8f)))
                                Box(Modifier.size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.background))
                                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color.White.copy(alpha=0.15f), Color.Transparent, Color.White.copy(alpha=0.15f), Color.Transparent, Color.White.copy(alpha=0.15f)))))
                            }
                        } else {
                            FallbackCover(Modifier.fillMaxSize(), snapshot.currentTitle, artistName ?: snapshot.currentArtist, albumTitle, track?.codec, compact = false)
                        }
                        androidx.compose.material3.FloatingActionButton(
                            onClick = {
                                track?.let {
                                    isFavorite = !isFavorite
                                    kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { database.trackDao().setFavorite(it.id, isFavorite) }
                                }
                            },
                            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).size(48.dp),
                            containerColor = Color.Black.copy(alpha = .62f),
                            contentColor = if (isFavorite) Color(0xFFFF6B9A) else Color.White
                        ) {
                            Icon(if (isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Favorite")
                        }
                    }
                }
            }
        }

        Text(snapshot.currentTitle ?: "Nothing playing", style = if (compactPortrait) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall, color = primaryTextColor, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(artistName ?: snapshot.currentArtist.orEmpty(), style = MaterialTheme.typography.titleMedium, color = artistAlbumColor, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clickable(enabled = !artistName.isNullOrBlank()) { onOpenCollection?.invoke("artist", artistName.orEmpty()) })
            if (!albumTitle.isNullOrBlank()) {
                Text("  ·  ", color = artistAlbumColor)
                Text(albumTitle, style = MaterialTheme.typography.titleMedium, color = artistAlbumColor, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false).clickable { onOpenCollection?.invoke("album", albumTitle) })
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            val quality = when {
                snapshot.aac128Requested -> "AAC 128K"
                track?.codec?.lowercase()?.let { it in listOf("flac", "wav") } == true &&
                    (track?.bitDepth ?: 0) > 16 && (track?.bitrate ?: 0) > 1500 -> "HI-RES"
                track?.codec?.lowercase()?.let { it in listOf("flac", "alac", "wav") } == true -> "LOSSLESS"
                else -> "LOSSY"
            }
            val qualityColor = when (quality) {
                "HI-RES" -> Color(0xFFF5C451)
                "LOSSLESS" -> Color(0xFF4FD1A5)
                else -> MaterialTheme.colorScheme.secondary
            }
            Box(
                Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(50))
                    .background(qualityColor.copy(alpha = 0.14f))
                    .border(1.dp, qualityColor.copy(alpha = .55f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
            Column {
                Text(if (snapshot.aac128Requested) "AAC 128 kbps · Nguồn: ${formatLabel(track?.codec)}" else "${formatLabel(track?.codec)} · ${shortSampleRate(track?.sampleRate)} · ${formatBytes(track?.fileSize)} · ${track?.bitrate?.let { "${it}k" } ?: "—"} · ${track?.bitDepth?.let { "${it}b" } ?: "—"}", color = primaryTextColor, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            }
            IconButton(onClick = { showQueue = true }, enabled = snapshot.queue.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Danh sách đang phát", tint = primaryTextColor)
            }
            Box {
                IconButton(onClick = { showMenu = true }) { Text("⋮", color = primaryTextColor, style = MaterialTheme.typography.titleLarge) }
                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                    DropdownMenuItem(text = { Text("Thông tin ca khúc") }, onClick = { showMenu = false; showTrackInfo = true })
                    DropdownMenuItem(text = { Text("Thêm vào danh sách phát") }, onClick = { showMenu = false; showAddToPlaylist = true }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.QueueMusic, null) })
                    DropdownMenuItem(text = { Text("Sửa metadata / cover") }, onClick = { showMenu = false; showCoverEditor = true })
                    DropdownMenuItem(text = { Text("Sửa thông tin metadata") }, onClick = { showMenu = false; showMetadataEditor = true })
                    DropdownMenuItem(text = { Text("Ép dịch lại lyric hiện tại") }, onClick = { showMenu = false; forceTranslateCurrentLyrics() }, enabled = !effectiveLyrics.isNullOrBlank())
                    DropdownMenuItem(text = { Text("Tìm lyric thủ công") }, onClick = { showMenu = false; manualResult = null; showManualLyrics = true })
                    DropdownMenuItem(text = { Text("Đồng bộ lyric (± giây)") }, onClick = { showMenu = false; showLyricSync = true }, enabled = lrcLines.isNotEmpty())
                    DropdownMenuItem(text = { Text("Phát lyric toàn màn hình") }, onClick = { showMenu = false; showFullscreenLyrics = true }, enabled = lrcLines.isNotEmpty())
                    DropdownMenuItem(text = { Text("Sleep timer") }, onClick = { showMenu = false; showSleepTimer = true })
                }
            }
        }

        PlaybackProgressContent(controller) { progress ->
        val latestProgress by androidx.compose.runtime.rememberUpdatedState(progress)
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (compactPortrait) 86.dp else 102.dp)
                .pointerInput(snapshot.currentUri) {
                    var preview = latestProgress.positionMs
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            nowPlayingViewModel.setWaveformSeeking(true)
                            preview = latestProgress.positionMs
                            nowPlayingViewModel.setWaveformPreviewPosition(preview)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val durationMs = latestProgress.durationMs
                            if (durationMs > 0) {
                                preview = (preview + dragAmount.x.toLong() * durationMs / size.width)
                                    .coerceIn(0L, durationMs)
                                nowPlayingViewModel.setWaveformPreviewPosition(preview)
                            }
                        },
                        onDragEnd = {
                            controller.seekTo(preview)
                            nowPlayingViewModel.setWaveformPreviewPosition(null)
                            nowPlayingViewModel.setWaveformSeeking(false)
                        },
                        onDragCancel = {
                            nowPlayingViewModel.setWaveformPreviewPosition(null)
                            nowPlayingViewModel.setWaveformSeeking(false)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            WaveformProgress(progress.positionMs, progress.durationMs, snapshot.currentUri ?: "", controller::seekTo, Modifier.matchParentSize().padding(vertical = 8.dp), onPreviewPosition = { nowPlayingViewModel.setWaveformPreviewPosition(it) }, onSeekingChanged = { nowPlayingViewModel.setWaveformSeeking(it) })
            waveformPreviewPosition?.let { preview ->
                Text("${formatTime(preview)} / ${formatTime(progress.durationMs)}", color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .72f)).padding(horizontal = 8.dp, vertical = 4.dp))
            }
            androidx.compose.animation.AnimatedVisibility(visible = true) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .alpha(if (waveformSeeking) 0f else 1f)
                    .pointerInput(snapshot.currentUri) {
                        var preview = latestProgress.positionMs
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                nowPlayingViewModel.setWaveformSeeking(true)
                                preview = latestProgress.positionMs
                                nowPlayingViewModel.setWaveformPreviewPosition(preview)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val durationMs = latestProgress.durationMs
                                if (durationMs > 0) {
                                    preview = (preview + dragAmount.x.toLong() * durationMs / size.width)
                                        .coerceIn(0L, durationMs)
                                    nowPlayingViewModel.setWaveformPreviewPosition(preview)
                                }
                            },
                            onDragEnd = {
                                controller.seekTo(preview)
                                nowPlayingViewModel.setWaveformPreviewPosition(null)
                                nowPlayingViewModel.setWaveformSeeking(false)
                            },
                            onDragCancel = {
                                nowPlayingViewModel.setWaveformPreviewPosition(null)
                                nowPlayingViewModel.setWaveformSeeking(false)
                            },
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
            IconButton(onClick = controller::previous, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(transportButtonSize)) { Icon(Icons.Outlined.FastRewind, "Previous", tint = primaryTextColor, modifier = Modifier.size(if (compactPortrait) 40.dp else 48.dp)) }
            IconButton(
                onClick = { controller.setShuffleEnabled(!snapshot.shuffleEnabled) },
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (snapshot.shuffleEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
            ) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (snapshot.shuffleEnabled) MaterialTheme.colorScheme.primary else primaryTextColor, modifier = Modifier.size(30.dp)) }
            val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by androidx.compose.animation.core.animateFloatAsState(targetValue = if (isPressed) 0.85f else 1f)
            IconButton(
                onClick = { if (snapshot.isPlaying) controller.pause() else controller.play() },
                enabled = snapshot.currentIndex >= 0,
                interactionSource = interactionSource,
                modifier = Modifier
                    .size(playButtonSize)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)))
            ) {
                Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Play or pause", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(if (compactPortrait) 42.dp else 48.dp))
            }
            IconButton(
                onClick = {
                    val nextMode = when (snapshot.repeatMode) {
                        androidx.media3.common.Player.REPEAT_MODE_OFF -> androidx.media3.common.Player.REPEAT_MODE_ALL
                        androidx.media3.common.Player.REPEAT_MODE_ALL -> androidx.media3.common.Player.REPEAT_MODE_ONE
                        else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                    }
                    controller.setRepeatMode(nextMode)
                },
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (snapshot.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
            ) {
                Icon(
                    if (snapshot.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                    "Repeat",
                    tint = if (snapshot.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else primaryTextColor,
                    modifier = Modifier.size(30.dp)
                )
            }
             IconButton(onClick = controller::next, enabled = snapshot.currentIndex >= 0, modifier = Modifier.size(transportButtonSize)) { Icon(Icons.Outlined.FastForward, "Next", tint = primaryTextColor, modifier = Modifier.size(if (compactPortrait) 40.dp else 48.dp)) }
            }
            }
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(progress.positionMs), color = secondaryTextColor, style = MaterialTheme.typography.labelSmall)
                Text(formatTime(progress.durationMs), color = secondaryTextColor, style = MaterialTheme.typography.labelSmall)
            }
        }
        NowPlayingLyricPreview(
            lyric = lrcLines.getOrNull(activeIndex)?.text,
            translation = if (showTranslation) nearestTranslatedText(
                translatedLines,
                lrcLines.getOrNull(activeIndex)?.timeMs ?: 0L,
                translationPlainLines,
                activeIndex,
            ) else null,
            positionMs = progress.positionMs,
            lineStartMs = lrcLines.getOrNull(activeIndex)?.timeMs,
            lineEndMs = karaokeLineEnd(lrcLines, activeIndex, progress.durationMs),
        )
        }
        if (lyricsStatus.isNotBlank()) Text(lyricsStatus, color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelSmall)
        Text(
            snapshot.errorMessage ?: listOfNotNull(snapshot.sourceLabel, snapshot.transportLabel, snapshot.outputDevice).joinToString(" · "),
            color = if (snapshot.errorMessage != null) MaterialTheme.colorScheme.error else secondaryTextColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        if (usbAudioStatus.enabled && usbAudioStatus.connected) {
            val usbVerification = UsbAudioPolicy.playbackVerification(context)
            Card(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = usbCallbackPresentation.containerColor.copy(alpha = 0.20f)),
            ) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("USB DAC/AMP · ${usbCallbackPresentation.shortText}", style = MaterialTheme.typography.labelLarge, color = usbCallbackPresentation.containerColor)
                    Text(usbCallbackPresentation.detail.ifBlank { usbVerification.title }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text("Thiết bị: ${usbAudioStatus.name} · Route: ${usbRouteStatus.ifBlank { "đang chờ xác minh" }}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (aaudioCallbackActive) {
                        Text("Đường phát: AAudio PCM native · Strict ${if (usbStrictMode) "bật" else "tắt"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    } else {
                        Text("Nguồn: ${usbFormatStatus.ifBlank { "đang đọc định dạng" }}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text("AudioTrack: ${usbRenderStatus.ifBlank { "chờ khởi tạo" }} · Strict ${if (usbStrictMode) "bật" else "tắt"}", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    if (showAddToPlaylist && track != null) {
        val db = remember(context) { hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider.get(context) }
        val playlists by db.playlistDao().observeAll().collectAsStateWithLifecycle(emptyList())
        val scope = rememberCoroutineScope()
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAddToPlaylist = false },
            title = { Text("Thêm vào danh sách phát") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(playlists, key = { it.id }) { playlist ->
                        Text(playlist.name, Modifier.fillMaxWidth().clickable {
                            val trackId = track?.id ?: return@clickable
                            scope.launchLibraryMutation {
                                runCatching { db.playlistDao().appendTrack(playlist.id, trackId) }
                                showAddToPlaylist = false
                            }
                        }.padding(16.dp))
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showAddToPlaylist = false }) { Text("Đóng") } }
        )
    }

    if (showQueue) QueueDialog(
        queue = snapshot.queue,
        currentIndex = snapshot.currentIndex,
        isPlaying = snapshot.isPlaying,
        controller = controller,
        onDismiss = { showQueue = false },
    )
    }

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
                        lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã đồng bộ và lưu lyric", "Lyrics synced and saved")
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
        AlertDialog(onDismissRequest = { showManualLyrics = false }, title = { Text("Tìm lyric thủ công") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(manualQuery, { manualQuery = it }, label = { Text("Nghệ sĩ - Tên bài hát") }, singleLine = true)
                Button(onClick = { scope.launch { manualSearching = true; try { manualResult = null; lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đang tìm lyric thủ công...", "Searching for lyrics..."); val parts = manualQuery.split(" - ", limit = 2); val artist = parts.getOrNull(0)?.trim()?.takeIf { parts.size > 1 && it.isNotBlank() }; val title = (if (parts.size > 1) parts[1] else parts[0]).trim(); manualResult = withContext(Dispatchers.IO) { LyricsProviders.chain(context).find(LyricsRequest(null, title, artist))?.result }; lyricsStatus = if (manualResult == null) hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Không tìm thấy lyric. Hãy nhập theo dạng Nghệ sĩ - Tên bài hát.", "No lyrics found. Try the form Artist - Title.") else hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã tìm thấy lyric, hãy chọn để lưu", "Lyrics found, choose them to save") } finally { manualSearching = false } } }, enabled = manualQuery.isNotBlank() && !manualSearching) { Text(if (manualSearching) "Đang tìm..." else "Tìm kiếm") }
                manualResult?.let { result ->
                    Text(if (!result.syncedLyrics.isNullOrBlank()) "Đã tìm thấy lyric đồng bộ (LRC)" else "Đã tìm thấy lyric thường")
                    Text((result.syncedLyrics ?: result.plainLyrics).orEmpty().take(700), maxLines = 10, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { scope.launchLibraryMutation { val content = result.syncedLyrics ?: result.plainLyrics.orEmpty(); if (content.isBlank()) { lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Lyric rỗng, không thể lưu", "Lyrics are empty, nothing to save") } else { loadedLyrics = content; withContext(Dispatchers.IO) { snapshot.currentUri?.let { uri -> database.trackDao().findByUri(uri)?.let { current -> val id = database.lyricsDao().upsert(hires.vppdangngoan.vthiresaudio.core.database.LyricsEntity(uri = uri, content = content, updatedAt = System.currentTimeMillis())); database.trackDao().setLyricsId(current.id, id) } } }; lyricsStatus = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(context, "Đã tải lyric thủ công", "Lyrics saved"); showManualLyrics = false } } }) { Text("Chọn và tải về") }
                }
            }
        }, confirmButton = { TextButton(onClick = { showManualLyrics = false }) { Text("Đóng") } })
    }
}

@Composable
private fun QueueDialog(
    queue: List<QueueEntry>,
    currentIndex: Int,
    isPlaying: Boolean,
    controller: PlaybackController,
    onDismiss: () -> Unit,
) {
    val queueState = androidx.compose.foundation.lazy.rememberLazyListState()
    val queueArtworks = rememberQueueArtworkModels(queue, queueState)
    androidx.compose.runtime.LaunchedEffect(queue, currentIndex) {
        val listIdx = queue.indexOfFirst { it.index == currentIndex }
        if (listIdx >= 0) queueState.scrollToItem(listIdx.coerceAtMost(queue.lastIndex))
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Đang phát · ${queue.size} bài", style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onDismiss) { Icon(Icons.Outlined.Close, "Đóng") }
                }
                LazyColumn(state = queueState, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxHeight(0.75f)) {
                    items(queue, key = { it.entryId }, contentType = { "queue" }) { entry ->
                        val active = entry.index == currentIndex
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).clickable { if (!active) controller.skipToQueueItem(entry.index); onDismiss() }.semantics { selected = active; if (active) stateDescription = if (isPlaying) "Đang phát" else "Đã tạm dừng" }.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            QueueArtwork(queueArtworks[entry.mediaId], active, isPlaying)
                            Column(Modifier.weight(1f)) {
                                Text(entry.title ?: "Không rõ tên", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(entry.artist ?: "", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${entry.index + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricSyncDialog(lyrics: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var offsetText by remember { mutableStateOf("0") }
    val offsetSeconds = offsetText.replace(',', '.').toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Đồng bộ lyric") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Nhập số giây cần điều chỉnh. Số dương làm lyric hiện trễ hơn, số âm làm lyric hiện sớm hơn.")
                OutlinedTextField(
                    value = offsetText,
                    onValueChange = { offsetText = it.filter { ch -> ch.isDigit() || ch == '-' || ch == '+' || ch == '.' || ch == ',' }.take(8) },
                    label = { Text("Độ lệch (giây)") },
                    placeholder = { Text("Ví dụ: 1.5 hoặc -2") },
                    singleLine = true,
                )
                Text("Điều chỉnh nhanh", style = MaterialTheme.typography.labelLarge)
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
                Text("Chỉ các dòng có mốc thời gian LRC sẽ được thay đổi; phần lời và thông tin bài hát được giữ nguyên.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (offsetSeconds != null) onSave(shiftLrc(lyrics, offsetSeconds)) },
                enabled = offsetSeconds != null,
            ) { Text("Lưu trực tiếp") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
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

internal fun detectLyricsLanguage(text: String): String {
    val marks = "ăâđêôơưĂÂĐÊÔƠƯáàảãạấầẩẫậắằẳẵặéèẻẽẹếềểễệíìỉĩịóòỏõọốồổỗộớờởỡợúùủũụứừửữựýỳỷỹỵ"
    return if (text.any { it in marks }) "vi" else "en"
}

@Composable
private fun NowPlayingLyricPreview(lyric: String?, translation: String?, positionMs: Long = 0L, lineStartMs: Long? = null, lineEndMs: Long? = null) {
    if (lyric.isNullOrBlank() && translation.isNullOrBlank()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
        if (visualMode && !lyric.isNullOrBlank()) {
            val words = lyric.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val fraction = if (lineStartMs != null && lineEndMs != null && lineEndMs > lineStartMs) {
                ((positionMs + KARAOKE_LEAD_MS - lineStartMs).toFloat() / (lineEndMs - lineStartMs)).coerceIn(0f, 1f)
            } else 0f
            val highlighted = (fraction * words.size).toInt().coerceIn(0, words.size)
            Text(buildAnnotatedString {
                words.forEachIndexed { index, word ->
                    withStyle(androidx.compose.ui.text.SpanStyle(color = if (index < highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)) { append(word) }
                    if (index < words.lastIndex) append(" ")
                }
            }, style = MaterialTheme.typography.titleLarge, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            Text(lyric.orEmpty(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (!translation.isNullOrBlank()) Text(translation, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun LandscapeNowPlaying(
    modifier: Modifier,
    snapshot: hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackSnapshot,
    artwork: android.graphics.Bitmap?,
    track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity?,
    artistName: String?,
    albumTitle: String?,
    controller: PlaybackController,
    onDismiss: (() -> Unit)?,
    onOpenQueue: (() -> Unit)?,
    onOpenCollection: ((String, String) -> Unit)?,
    currentLyric: String?,
    translatedLyric: String?,
    onOpenFullscreenLyrics: () -> Unit,
    lines: List<LrcLine>,
    activeIndex: Int,
    usbNowPlayingStatus: String?,
    menuContent: @Composable ((() -> Unit)) -> Unit,
) {
    val isDarkTheme = isSystemInDarkTheme()
    val primaryTextColor = MaterialTheme.colorScheme.onBackground
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val artistAlbumColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.82f)
    var showMenu by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    // Keep the bottom controls above the landscape navigation bar. The previous
    // full-height row allowed the navigation bar to cover the lyric/action area.
    Box(modifier.fillMaxSize()) {
    Row(
        Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
        val isPlaying = snapshot.isPlaying
        val currentRotation = rememberCoverRotation(isPlaying && visualMode)
        Box(Modifier.weight(.42f).fillMaxHeight().aspectRatio(1f).padding(8.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .graphicsLayer { rotationZ = currentRotation?.value ?: 0f; shadowElevation = 0f }, contentAlignment = Alignment.Center) {
            if (artwork != null) {
                androidx.compose.foundation.Image(artwork.asImageBitmap(), "Album artwork", Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                if (visualMode) {
                    Box(Modifier.size(70.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.Black.copy(alpha=0.8f)))
                    Box(Modifier.size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.background))
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.sweepGradient(listOf(Color.White.copy(alpha=0.15f), Color.Transparent, Color.White.copy(alpha=0.15f), Color.Transparent, Color.White.copy(alpha=0.15f)))))
                }
            }
            else FallbackCover(Modifier.fillMaxSize(), snapshot.currentTitle, artistName ?: snapshot.currentArtist, albumTitle, track?.codec, compact = false)
        }
        Column(Modifier.weight(.58f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(snapshot.currentTitle ?: "Nothing playing", style = MaterialTheme.typography.headlineSmall, color = primaryTextColor, maxLines = 1)
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                val artist = artistName ?: snapshot.currentArtist
                if (!artist.isNullOrBlank()) {
                    Text(artist, style = MaterialTheme.typography.titleMedium, color = artistAlbumColor, maxLines = 1,
                        modifier = Modifier.clickable { onOpenCollection?.invoke("artist", artist) })
                }
                if (!artist.isNullOrBlank() && !albumTitle.isNullOrBlank()) Text(" · ", style = MaterialTheme.typography.titleMedium, color = artistAlbumColor)
                if (!albumTitle.isNullOrBlank()) {
                    Text(albumTitle, style = MaterialTheme.typography.titleMedium, color = artistAlbumColor, maxLines = 1,
                        modifier = Modifier.clickable { onOpenCollection?.invoke("album", albumTitle) })
                }
            }
            PlaybackProgressContent(controller) { progress ->
                WaveformProgress(progress.positionMs, progress.durationMs, snapshot.currentUri ?: "", controller::seekTo)
            }
            Text(if (snapshot.aac128Requested) "AAC 128 kbps · Nguồn: ${formatLabel(track?.codec)}" else "${formatLabel(track?.codec)} · ${shortSampleRate(track?.sampleRate)} · ${track?.bitrate?.let { "${it}k" } ?: "—"} · ${track?.bitDepth?.let { "${it}bit" } ?: "—"} · ${formatBytes(track?.fileSize)}", color = primaryTextColor, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(
                listOfNotNull(snapshot.sourceLabel, snapshot.transportLabel, snapshot.outputDevice?.let { "Đầu ra: $it" }).joinToString(" · "),
                color = secondaryTextColor,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            usbNowPlayingStatus?.let { Text("USB Hi-Fi · $it", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = controller::previous, modifier = Modifier.size(64.dp)) { Icon(Icons.Outlined.FastRewind, "Previous", tint = primaryTextColor, modifier = Modifier.size(48.dp)) }
                IconButton(
                onClick = { controller.setShuffleEnabled(!snapshot.shuffleEnabled) },
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (snapshot.shuffleEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
            ) { Icon(Icons.Outlined.Shuffle, "Shuffle", tint = if (snapshot.shuffleEnabled) MaterialTheme.colorScheme.primary else primaryTextColor, modifier = Modifier.size(30.dp)) }
                IconButton(onClick = { if (snapshot.isPlaying) controller.pause() else controller.play() }, modifier = Modifier.size(76.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)))) { Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Play", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(44.dp)) }
                IconButton(
                onClick = {
                    val nextMode = when (snapshot.repeatMode) {
                        androidx.media3.common.Player.REPEAT_MODE_OFF -> androidx.media3.common.Player.REPEAT_MODE_ALL
                        androidx.media3.common.Player.REPEAT_MODE_ALL -> androidx.media3.common.Player.REPEAT_MODE_ONE
                        else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                    }
                    controller.setRepeatMode(nextMode)
                },
                modifier = Modifier.size(52.dp).clip(androidx.compose.foundation.shape.CircleShape).background(if (snapshot.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else Color.Transparent)
            ) {
                Icon(
                    if (snapshot.repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat,
                    "Repeat",
                    tint = if (snapshot.repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else primaryTextColor,
                    modifier = Modifier.size(30.dp)
                )
            }
                IconButton(onClick = controller::next, modifier = Modifier.size(64.dp)) { Icon(Icons.Outlined.FastForward, "Next", tint = primaryTextColor, modifier = Modifier.size(48.dp)) }
            }
            Row(
                Modifier
                    .zIndex(8f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { onOpenQueue?.invoke() },
                    enabled = onOpenQueue != null,
                    modifier = Modifier.height(36.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                ) { Icon(Icons.AutoMirrored.Outlined.QueueMusic, "Queue", tint = primaryTextColor, modifier = Modifier.size(20.dp)); Text(" Queue", color = primaryTextColor, style = MaterialTheme.typography.labelLarge) }
                MiniPlayerProgressText(controller)
                androidx.compose.material3.OutlinedButton(
                    onClick = onOpenFullscreenLyrics,
                    enabled = lines.isNotEmpty(),
                    modifier = Modifier.height(36.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = .7f)),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = primaryTextColor),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                ) {
                    Text("LYRIC", style = MaterialTheme.typography.labelLarge)
                }
            }
            // Reserve enough room for both lyric lines. The previous clipped 64dp slot
            // cut glyphs on devices whose scaled text needs more vertical space.
            Box(Modifier.height(80.dp)) {
                PlaybackProgressContent(controller) { progress ->
                    NowPlayingLyricPreview(
                        currentLyric,
                        translatedLyric,
                        progress.positionMs,
                        lines.getOrNull(activeIndex)?.timeMs,
                        karaokeLineEnd(lines, activeIndex, progress.durationMs),
                    )
                }
            }
        }
    }
    Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp).zIndex(20f)) {
        IconButton(
            onClick = { showMenu = true },
            modifier = Modifier.size(56.dp),
        ) {
            Icon(
                Icons.Outlined.MoreVert,
                contentDescription = "More options",
                tint = primaryTextColor,
                modifier = Modifier.size(28.dp),
            )
        }
        DropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
            properties = androidx.compose.ui.window.PopupProperties(focusable = true),
        ) {
            menuContent { showMenu = false }
        }
    }
    }
}

@Composable
private fun TrackInfoDialog(
    track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity?,
    albumTitle: String?,
    artistName: String?,
    snapshot: hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackSnapshot,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth(0.94f), shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f))) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = .14f), Color.Transparent))).padding(22.dp)) {
                Text("THÔNG TIN CA KHÚC", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(track?.title ?: snapshot.currentTitle ?: "Chưa có thông tin", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2)
                Text(listOfNotNull(artistName ?: track?.albumArtist ?: snapshot.currentArtist, albumTitle).joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                androidx.compose.foundation.layout.Spacer(Modifier.height(14.dp))
                Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    InfoSection("ĐƯỜNG ÂM THANH") {
                        InfoRow("Nguồn", snapshot.sourceLabel ?: "Chưa xác định")
                        InfoRow("Trạng thái", snapshot.transportLabel ?: "Chưa xác định")
                        InfoRow("Thiết bị dự kiến", snapshot.outputDevice ?: "Chưa xác định")
                        InfoRow("Định dạng đầu ra", "Android chưa xác minh")
                        Text("Thông số nguồn lấy từ metadata bài hát. Thiết bị dự kiến có thể khác tuyến đang phát; Android chưa xác nhận định dạng thực tế tại DAC.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (track == null) {
                        InfoSection("ĐỊNH DẠNG NGUỒN · METADATA") {
                            InfoRow("Định dạng", snapshot.codec ?: "Chưa xác định")
                            InfoRow("Sample rate", snapshot.sampleRate?.let { "$it Hz" } ?: "Chưa xác định")
                            InfoRow("Bit depth", snapshot.bitDepth?.let { "$it bit" } ?: "Chưa xác định")
                            InfoRow("Bitrate", snapshot.bitrate?.let { "$it kbps" } ?: "Chưa xác định")
                        }
                    }
                    if (track != null) {
                        InfoSection("BÀI HÁT") {
                            InfoRow("Nghệ sĩ", artistName ?: track.albumArtist ?: "—")
                            InfoRow("Album", albumTitle ?: "—")
                            InfoRow("Thể loại", track.genre ?: "—")
                            InfoRow("Năm", track.year?.toString() ?: "—")
                            InfoRow("Track / Disc", listOfNotNull(track.trackNumber?.toString(), track.discNumber?.toString()).joinToString(" / ").ifBlank { "—" })
                        }
                        InfoSection("ĐỊNH DẠNG NGUỒN · METADATA") {
                            InfoRow("Định dạng", track.codec ?: "—")
                            InfoRow("Thời lượng", formatTime(track.durationMs ?: 0L))
                            InfoRow("Dung lượng", formatBytes(track.fileSize))
                            InfoRow("Bitrate", track.bitrate?.let { "${it} kbps" } ?: "—")
                            InfoRow("Sample rate", track.sampleRate?.let { "$it Hz" } ?: "—")
                            InfoRow("Bit depth / kênh", listOfNotNull(track.bitDepth?.let { "$it bit" }, track.channels?.let { "$it ch" }).joinToString(" · ").ifBlank { "—" })
                        }
                        InfoSection("NGUỒN & TRẠNG THÁI") {
                            InfoRow("Đường dẫn", track.uri)
                            InfoRow("Thư mục", track.folder ?: "—")
                            InfoRow("Nguồn", "#${track.sourceId}")
                            InfoRow("Cover / Lyric", "${if (track.artworkId != null) "Có cover" else "Thiếu cover"} · ${if (track.lyricsId != null) "Có lyric" else "Thiếu lyric"}")
                            InfoRow("Yêu thích / lượt phát", "${if (track.isFavorite) "Có" else "Không"} · ${track.playCount}")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) { Button(onClick = onDismiss, shape = RoundedCornerShape(50)) { Text("Đóng") } }
            }
        }
    }
}

@Composable
private fun CoverEditorDialog(title: String, artist: String, onSearch: () -> Unit, onPick: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sửa metadata / cover") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("$title\n$artist", style = MaterialTheme.typography.titleMedium)
                Text("Chọn ảnh cover mới để lưu vào cache và cập nhật ngay cho bài hát này.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onSearch, modifier = Modifier.fillMaxWidth()) { Text("Tìm cover trên mạng") }
                Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) { Text("Thay cover từ máy") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@Composable
private fun MetadataEditorDialog(track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity, database: hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf((track.artistName ?: track.albumArtist).orEmpty()) }
    var albumArtist by remember { mutableStateOf(track.albumArtist.orEmpty()) }
    LaunchedEffect(track.artistId) {
        artist = withContext(Dispatchers.IO) { track.artistId?.let { database.trackDao().findArtistById(it)?.name } } ?: track.albumArtist.orEmpty()
    }
    var genre by remember { mutableStateOf(track.genre.orEmpty()) }
    var year by remember { mutableStateOf(track.year?.toString().orEmpty()) }
    var trackNo by remember { mutableStateOf(track.trackNumber?.toString().orEmpty()) }
    var discNo by remember { mutableStateOf(track.discNumber?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sửa metadata ca khúc") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lưu riêng trong ứng dụng; giữ thông tin đã sửa khi quét hoặc đồng bộ lại.")
                if (track.metadataEdited) TextButton(onClick = { scope.launchLibraryMutation {
                    database.trackDao().clearMetadataOverride(track.id)
                    onDismiss()
                } }) { Text("Dùng lại thông tin từ nguồn ở lần quét tiếp theo") }
                OutlinedTextField(title, { title = it }, label = { Text("Tên bài hát") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(artist, { artist = it }, label = { Text("Nghệ sĩ biểu diễn") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(albumArtist, { albumArtist = it }, label = { Text("Nghệ sĩ album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(genre, { genre = it }, label = { Text("Thể loại") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(year, { year = it.filter(Char::isDigit).take(4) }, label = { Text("Năm") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(trackNo, { trackNo = it.filter(Char::isDigit).take(3) }, label = { Text("Track") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(discNo, { discNo = it.filter(Char::isDigit).take(2) }, label = { Text("Disc") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (title.isNotBlank()) scope.launchLibraryMutation {
                    withContext(Dispatchers.IO) {
                        database.trackDao().editMetadata(track.id, title.trim(), artist.trim().ifBlank { null }, albumArtist.trim().ifBlank { null }, genre.trim().ifBlank { null }, year.toIntOrNull(), trackNo.toIntOrNull(), discNo.toIntOrNull())
                    }
                    onDismiss()
                }
            }, enabled = title.isNotBlank()) { Text("Lưu") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Hủy") } },
    )
}

@Composable
private fun InfoSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer), shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(0.38f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(0.62f))
    }
}

@Composable
private fun SleepTimerDialog(controller: PlaybackController, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Sleep timer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Dừng nhạc sau thời gian", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 60).forEach { minutes ->
                        androidx.compose.material3.FilledTonalButton(onClick = { controller.setSleepTimerMinutes(minutes); onDismiss() }, modifier = Modifier.weight(1f)) { Text("${minutes}p") }
                    }
                }
                Text("Dừng nhạc sau số bài", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 3, 5).forEach { songs ->
                        androidx.compose.material3.FilledTonalButton(onClick = { controller.setSleepTimerSongs(songs); onDismiss() }, modifier = Modifier.weight(1f)) { Text("$songs bài") }
                    }
                }
                TextButton(onClick = { controller.cancelSleepTimer(); onDismiss() }) { Text("Hủy hẹn giờ") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@Composable
private fun SpectrumDialog(audioSessionId: Int, title: String?, onDismiss: () -> Unit) {
    val bars = remember { androidx.compose.runtime.mutableStateListOf<Float>().apply { repeat(32) { add(0f) } } }
    var status by remember { mutableStateOf("Đang kết nối audio session…") }
    DisposableEffect(audioSessionId) {
        if (audioSessionId == 0) {
            status = "Không lấy được audio session của bài đang phát. Hãy đóng và mở lại Spectrum sau khi nhạc đã phát."
            return@DisposableEffect onDispose { }
        }
        val visualizer = runCatching { android.media.audiofx.Visualizer(audioSessionId) }.getOrElse {
            status = "Không thể đọc phổ tần số: ${it.message ?: it.javaClass.simpleName}"
            return@DisposableEffect onDispose { }
        }
        visualizer.captureSize = android.media.audiofx.Visualizer.getCaptureSizeRange().last()
        visualizer.setDataCaptureListener(object : android.media.audiofx.Visualizer.OnDataCaptureListener {
            override fun onWaveFormDataCapture(v: android.media.audiofx.Visualizer?, data: ByteArray?, samplingRate: Int) = Unit
            override fun onFftDataCapture(v: android.media.audiofx.Visualizer?, data: ByteArray, samplingRate: Int) {
                status = "Đang nhận dữ liệu phổ tần số"
                for (i in bars.indices) {
                    val index = 2 + i * 2
                    if (index + 1 < data.size) {
                        val magnitude = kotlin.math.hypot(data[index].toDouble(), data[index + 1].toDouble()).toFloat() / 180f
                        bars[i] = (magnitude * 2.2f).coerceIn(0f, 1f)
                    }
                }
            }
        }, android.media.audiofx.Visualizer.getMaxCaptureRate() / 2, false, true)
        visualizer.enabled = true
        status = "Đang chờ dữ liệu âm thanh…"
        onDispose { runCatching { visualizer.enabled = false; visualizer.release() } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Spectrum") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title.orEmpty(), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val spectrumColor = MaterialTheme.colorScheme.primary
                Canvas(Modifier.fillMaxWidth().height(180.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))) {
                    val gap = size.width / bars.size
                    bars.forEachIndexed { index, value ->
                        drawRoundRect(spectrumColor, androidx.compose.ui.geometry.Offset(index * gap + gap * .18f, size.height * (1f - value)), androidx.compose.ui.geometry.Size(gap * .64f, size.height * value), cornerRadius = androidx.compose.ui.geometry.CornerRadius(gap * .25f))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

@Composable
private fun FullscreenLyricsDialog(lines: List<LrcLine>, translated: List<LrcLine>, plainTranslation: List<String>, activeIndex: Int, positionMs: Long, durationMs: Long, artwork: androidx.compose.ui.graphics.ImageBitmap?, title: String?, artist: String?, fileInfo: String, onDismiss: () -> Unit) {
    val lyricFont = FullscreenLyricsFontPreferences.observe()
    val typography = MaterialTheme.typography
    val currentStyle = remember(lyricFont, typography) { lyricFont.style(typography.displayMedium) }
    val otherStyle = remember(lyricFont, typography) { lyricFont.style(typography.headlineSmall) }
    val translationStyle = remember(lyricFont, typography) { lyricFont.style(typography.titleMedium) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val currentLine = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        LaunchedEffect(activeIndex, lyricFont) {
            if (activeIndex in lines.indices) currentLine.bringIntoView()
        }
        val dialogView = androidx.compose.ui.platform.LocalView.current
        val dialogWindow = (dialogView.parent as? DialogWindowProvider)?.window
        DisposableEffect(dialogWindow) {
            // Keep the display awake only while the full-screen lyric surface is open.
            dialogView.keepScreenOn = true
            dialogWindow?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (dialogWindow != null) {
                WindowCompat.setDecorFitsSystemWindows(dialogWindow, false)
                // Không gọi setStatusBarColor/setNavigationBarColor (deprecated ở API 35):
                // surface dialog đã nền đen và system bars bị ẩn ngay bên dưới.
                WindowInsetsControllerCompat(dialogWindow, dialogView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            onDispose {
                dialogView.keepScreenOn = false
                dialogWindow?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                if (dialogWindow != null) {
                    WindowInsetsControllerCompat(dialogWindow, dialogView).show(WindowInsetsCompat.Type.systemBars())
                    WindowCompat.setDecorFitsSystemWindows(dialogWindow, true)
                }
            }
        }
        Surface(Modifier.fillMaxSize().clickable { onDismiss() }, color = Color.Black) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1440), Color(0xFF07080D), Color(0xFF2A0F24))))) {
            Column(Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, bottom = 112.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                val indexes = listOf(activeIndex - 1, activeIndex, activeIndex + 1, activeIndex + 2)
                indexes.forEach { index ->
                    val line = lines.getOrNull(index) ?: return@forEach
                    val translatedLine = translated.minByOrNull { kotlin.math.abs(it.timeMs - line.timeMs) }?.text ?: plainTranslation.getOrNull(index)
                    val current = index == activeIndex
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = if (current) 14.dp else 8.dp).then(if (current) Modifier.bringIntoViewRequester(currentLine) else Modifier)) {
                        val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
                        if (visualMode && current) {
                            KaraokeLineText(line.text, currentStyle, Color.White, LyricKaraokeColor, positionMs, line.timeMs, karaokeLineEnd(lines, index, durationMs), line.words)
                        } else {
                            Text(line.text, style = if (current) currentStyle else otherStyle, color = if (current) Color.White else Color.White.copy(alpha = .5f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        if (!translatedLine.isNullOrBlank()) Text(translatedLine, style = if (current) otherStyle else translationStyle, color = if (current) LyricTranslationColor else LyricTranslationColor.copy(alpha = .52f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
                    }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (artwork != null) androidx.compose.foundation.Image(artwork, "Album artwork", Modifier.size(64.dp).shadow(12.dp, RoundedCornerShape(14.dp)).clip(RoundedCornerShape(14.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Column(Modifier.padding(start = 10.dp)) {
                    Text(title ?: "Nothing playing", color = Color.White, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    Text(artist.orEmpty(), color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                    Text(fileInfo, color = LyricTranslationColor, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            }
        }
    }
}

@Composable
private fun WaveformProgress(position: Long, duration: Long, trackUri: String, onSeek: (Long) -> Unit, modifier: Modifier = Modifier, onPreviewPosition: (Long?) -> Unit = {}, onSeekingChanged: (Boolean) -> Unit = {}) {
    val isDarkTheme = isSystemInDarkTheme()
    val activeWaveColor = MaterialTheme.colorScheme.primary
    val inactiveWaveColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .32f)
    val waveformModifier = modifier
        .fillMaxWidth()
        .height(72.dp)
        .pointerInput(duration, position) {
            var finalPosition = position
            detectDragGesturesAfterLongPress(
                onDragStart = { offset ->
                    onSeekingChanged(true)
                    finalPosition = (offset.x / size.width * duration).toLong().coerceIn(0L, duration)
                    onPreviewPosition(finalPosition)
                },
                onDrag = { change, _ ->
                    change.consume()
                    if (duration > 0) {
                        finalPosition = (change.position.x / size.width * duration).toLong().coerceIn(0L, duration)
                        onPreviewPosition(finalPosition)
                    }
                },
                onDragEnd = {
                    onSeek(finalPosition)
                    onPreviewPosition(null)
                    onSeekingChanged(false)
                },
                onDragCancel = {
                    onPreviewPosition(null)
                    onSeekingChanged(false)
                },
            )
        }
        .pointerInput(duration) {
            detectTapGestures { offset ->
                if (duration > 0) {
                    val progress = offset.x / size.width
                    onSeek((progress * duration).toLong())
                }
            }
        }

    val seed = trackUri.hashCode()
    val random = remember(seed) { java.util.Random(seed.toLong()) }
    val bars = 64
    val heights = remember(seed) {
        FloatArray(bars) { 0.15f + random.nextFloat() * 0.85f }
    }

    Canvas(waveformModifier) {
        val progress = if (duration > 0) position.toFloat() / duration else 0f
        val gap = size.width / bars
        repeat(bars) { index ->
            val wave = heights[index] * size.height
            drawRoundRect(if (index / bars.toFloat() <= progress) activeWaveColor else inactiveWaveColor, Offset(index * gap, (size.height - wave) / 2), Size(gap * .62f, wave), CornerRadius(gap * .3f))
        }
    }
}

private fun formatBytes(bytes: Long?): String = when { bytes == null -> "—"; bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0); bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0); else -> "%.0f KB".format(bytes / 1_000.0) }

private fun formatLabel(codec: String?): String = codec.orEmpty().substringAfterLast('/').substringAfterLast('.').uppercase().ifBlank { "—" }

private fun shortSampleRate(rate: Int?): String = when {
    rate == null || rate <= 0 -> "—"
    rate % 1000 == 0 -> "${rate / 1000}kHz"
    rate >= 1000 -> "%.1f".format(rate / 1000.0).removeSuffix(".0") + "kHz"
    else -> "${rate}Hz"
}

@Composable
private fun KaraokeLineText(text: String, style: androidx.compose.ui.text.TextStyle, activeColor: Color, inactiveColor: Color, positionMs: Long, startMs: Long, endMs: Long?, timedWords: List<LyricWord>? = null) {
    if (!timedWords.isNullOrEmpty()) {
        // Enhanced LRC: each word lights up at its own time instead of an even split of the line.
        Text(buildAnnotatedString {
            timedWords.forEach { word ->
                val target = if (positionMs + KARAOKE_WORD_LEAD_MS >= word.startMs) activeColor else inactiveColor.copy(alpha = .55f)
                val animatedColor by androidx.compose.animation.animateColorAsState(target, androidx.compose.animation.core.tween(120), label = "karaoke-timed-word")
                withStyle(androidx.compose.ui.text.SpanStyle(color = animatedColor)) { append(word.text) }
            }
        }, style = style, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        return
    }
    val words = text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    val fraction = if (endMs != null && endMs > startMs) ((positionMs + KARAOKE_LEAD_MS - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f) else 0f
    val completed = (fraction * words.size).coerceIn(0f, words.size.toFloat())
    Text(buildAnnotatedString {
        words.forEachIndexed { index, word ->
            val target = if (index + 1 <= completed) activeColor else inactiveColor.copy(alpha = .55f)
            val animatedColor by androidx.compose.animation.animateColorAsState(target, androidx.compose.animation.core.tween(180), label = "karaoke-word")
            withStyle(androidx.compose.ui.text.SpanStyle(color = animatedColor)) { append(word) }
            if (index < words.lastIndex) append(" ")
        }
    }, style = style, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

private const val KARAOKE_LEAD_MS = 500L
/** Timed words already carry exact starts, so only a frame or two of lead hides the UI latency. */
private const val KARAOKE_WORD_LEAD_MS = 60L
private const val KARAOKE_MAX_LINE_MS = 3_500L

private fun karaokeLineEnd(lines: List<LrcLine>, index: Int, durationMs: Long): Long? {
    val start = lines.getOrNull(index)?.timeMs ?: return null
    val next = lines.getOrNull(index + 1)?.timeMs
    val naturalEnd = next ?: durationMs.takeIf { it > start } ?: return null
    // A large gap usually means the end of a lyric section or an instrumental
    // break. Do not stretch the last line of that section across the silence.
    return minOf(naturalEnd, start + KARAOKE_MAX_LINE_MS)
}

/**
 * Decode only a display-sized RGB_565 bitmap. Album art can be tens of
 * megapixels even when its compressed byte array is small; decoding it at the
 * original dimensions is enough to kill common 2 GB automotive head units.
 */
@Composable
private fun FallbackCover(modifier: Modifier, title: String?, artist: String?, album: String?, codec: String?, compact: Boolean) {
    val seed = (title.orEmpty() + artist.orEmpty()).hashCode()
    val first = Color(0xFF251B47 + (seed and 0x00101010))
    val second = Color(0xFF0B7285 + ((seed ushr 8) and 0x000F0F0F))
    Box(modifier.background(Brush.linearGradient(listOf(first, second))).padding(if (compact) 5.dp else 18.dp)) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (compact) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("VTHIRES", color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.labelSmall)
                Text("♫", color = Color.White.copy(alpha = .72f), style = MaterialTheme.typography.titleMedium)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(title?.ifBlank { "Unknown track" } ?: "Unknown track", color = Color.White, style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.headlineSmall, maxLines = if (compact) 2 else 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact) Text(artist?.ifBlank { "Unknown artist" } ?: "Unknown artist", color = Color.White.copy(alpha = .86f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact && !album.isNullOrBlank()) Text(album, color = Color.White.copy(alpha = .68f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth())
                if (!compact) Text(codec.orEmpty().uppercase().ifBlank { "AUDIO" }, color = Color.White.copy(alpha = .62f), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

private val LyricTranslationColor = Color(0xFFF5C451)
private val LyricKaraokeColor = Color(0xFFC9BFFF)

@Composable
private fun rememberCoverRotation(enabled: Boolean): androidx.compose.runtime.State<Float>? {
    if (!enabled) return null
    val transition = rememberInfiniteTransition(label = "cover rotation")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "cover angle",
    )
}

/** Small process-local cache: prevents MiniPlayer/NowPlaying from rereading the same cover on every recomposition. */
private object ArtworkMemoryCache {
    // LruCache's default size is entry count, so explicitly measure bytes.
    private val cache = object : LruCache<Long, ByteArray>(12 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: ByteArray): Int = value.size
    }
    @Synchronized fun get(id: Long): ByteArray? = cache.get(id)
    @Synchronized fun put(id: Long, bytes: ByteArray) {
        if (bytes.size <= 2 * 1024 * 1024) cache.put(id, bytes)
    }
}

private const val MINI_ARTWORK_MAX_EDGE = 192
private const val NOW_PLAYING_ARTWORK_MAX_EDGE = 768
private const val LYRICS_LOOKUP_RETRY_MS = 24L * 60 * 60 * 1000
private const val TRANSLATION_RETRY_MS = 6L * 60 * 60 * 1000

@Composable
fun QueueScreen(modifier: Modifier = Modifier, playbackController: PlaybackController? = null) {
    val context = LocalContext.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val ownedController = remember(context, playbackController) { if (playbackController == null) PlaybackController(context) else null }
    val controller = playbackController ?: requireNotNull(ownedController)
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    val queueState = androidx.compose.foundation.lazy.rememberLazyListState()
    val queueArtworks = rememberQueueArtworkModels(snapshot.queue, queueState)
    val queueScope = rememberCoroutineScope()
    LaunchedEffect(snapshot.currentUri, snapshot.currentIndex, snapshot.queue.isEmpty()) {
        val position = snapshot.queue.indexOfFirst { it.index == snapshot.currentIndex }
        if (position >= 0) queueState.scrollToItem((position - 1).coerceAtLeast(0))
    }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var queueItemHeightPx by remember { mutableStateOf(0) }
    DisposableEffect(ownedController) { onDispose { ownedController?.release() } }
    Column(
        modifier.fillMaxSize().padding(horizontal = if (isLandscape) 24.dp else 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column {
                Text("Đang phát", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Text("${snapshot.queue.size} bài hát", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            TextButton(enabled = snapshot.currentIndex >= 0 && snapshot.queue.isNotEmpty(), onClick = {
                val position = snapshot.queue.indexOfFirst { it.index == snapshot.currentIndex }
                if (position >= 0) queueScope.launch { queueState.scrollToItem((position - 1).coerceAtLeast(0)) }
            }) { Text("Bài đang phát") }
            var queueMenu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { queueMenu = true }) { Icon(Icons.Outlined.MoreVert, "Tùy chọn danh sách", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                DropdownMenu(expanded = queueMenu, onDismissRequest = { queueMenu = false }) {
                    DropdownMenuItem(text = { Text("Xóa các bài đã phát") }, enabled = snapshot.currentIndex > 0,
                        onClick = { controller.clearPlayedQueueItems(); queueMenu = false })
                    DropdownMenuItem(text = { Text("Xóa toàn bộ danh sách") }, enabled = snapshot.queue.isNotEmpty(),
                        onClick = { controller.clearQueue(); queueMenu = false })
                }
            }
        }
        if (snapshot.queue.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Chưa có bài hát trong danh sách", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (snapshot.queue.isNotEmpty()) LazyColumn(state = queueState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(snapshot.queue, key = { it.entryId }, contentType = { "queue" }) { entry ->
                val active = entry.index == snapshot.currentIndex
                var swipeOffset by remember(entry.entryId) { mutableFloatStateOf(0f) }
                val swipeModifier = if (!active) Modifier.pointerInput(entry.entryId) { detectHorizontalDragGestures(onHorizontalDrag = { change, drag -> change.consume(); swipeOffset += drag }, onDragCancel = { swipeOffset = 0f }, onDragEnd = { if (swipeOffset < -140f) controller.removeQueueEntry(entry.entryId); swipeOffset = 0f }) } else Modifier
                val isDragging = draggingIndex == entry.index
                Card(
                    swipeModifier
                        .offset { IntOffset(swipeOffset.roundToInt(), if (isDragging) dragOffset.roundToInt() else 0) }
                        .zIndex(if (isDragging) 1f else 0f)
                        .fillMaxWidth()
                        .onSizeChanged { queueItemHeightPx = it.height }
                        .clickable { if (!active) controller.skipToQueueItem(entry.index) }
                        .semantics { selected = active; if (active) stateDescription = if (snapshot.isPlaying) "Đang phát" else "Đã tạm dừng" },
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(containerColor = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        QueueArtwork(queueArtworks[entry.mediaId], active, snapshot.isPlaying)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title ?: entry.mediaId, color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(entry.artist ?: "", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = .75f) else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Text("${entry.index + 1}", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                        Box(
                            Modifier
                                .size(40.dp)
                                .semantics { contentDescription = "Nhấn giữ để đổi thứ tự bài hát" }
                                .pointerInput(entry.index, snapshot.queue.size, queueItemHeightPx) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = entry.index
                                            dragOffset = 0f
                                        },
                                        onDragCancel = {
                                            draggingIndex = null
                                            dragOffset = 0f
                                        },
                                        onDragEnd = {
                                            val from = draggingIndex
                                            if (from != null && queueItemHeightPx > 0) {
                                                val destination = (from + (dragOffset / queueItemHeightPx).roundToInt())
                                                    .coerceIn(0, snapshot.queue.lastIndex)
                                                if (destination != from) controller.moveQueueItem(from, destination)
                                            }
                                            draggingIndex = null
                                            dragOffset = 0f
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            dragOffset += amount.y
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) { Text("≡", color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant) }
                        IconButton(modifier = Modifier.size(40.dp), onClick = { if (active) pendingRemoval = entry.entryId else controller.removeQueueEntry(entry.entryId) }) { Icon(Icons.Outlined.Close, contentDescription = "Xóa khỏi danh sách phát", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        pendingRemoval?.let { entryId ->
            AlertDialog(onDismissRequest = { pendingRemoval = null }, title = { Text("Xóa bài đã chọn?") }, text = { Text("Bài này sẽ được xóa khỏi danh sách phát.") }, confirmButton = { Button(onClick = { controller.removeQueueEntry(entryId); pendingRemoval = null }) { Text("Xóa") } }, dismissButton = { Button(onClick = { pendingRemoval = null }) { Text("Hủy") } })
        }
    }
}

private fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}

data class LrcLine(val timeMs: Long, val text: String, val words: List<LyricWord>? = null)

/**
 * Nguồn phân tích LRC duy nhất cho UI player: ủy thác cho [LyricsParser] để regex,
 * chuẩn fraction (1 chữ số = trăm ms, 2 = chục ms, 3 = ms), lọc dòng trống và sắp xếp
 * chỉ tồn tại một nơi. Giữ kiểu [LrcLine] (timeMs non-null) vì UI cần phép tính index.
 */
private fun parseLrc(content: String): List<LrcLine> =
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
private fun nearestTranslatedText(
    translatedLines: List<LrcLine>,
    anchorMs: Long,
    plainLines: List<String>,
    plainIndex: Int,
): String? = translatedLines.minByOrNull { kotlin.math.abs(it.timeMs - anchorMs) }?.text
    ?: plainLines.getOrNull(plainIndex)

@Composable
fun PlayerProgressSlider(controller: PlaybackController) {
    val snapshot by controller.snapshot.collectAsStateWithLifecycle()
    val progress by controller.progress.collectAsStateWithLifecycle()
    Column(Modifier.padding(vertical = 12.dp)) {
        WaveformProgress(progress.positionMs, progress.durationMs, snapshot.currentUri ?: "", controller::seekTo)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(progress.positionMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Text(formatTime(progress.durationMs), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }
    }

}
