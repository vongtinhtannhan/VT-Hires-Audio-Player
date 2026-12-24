package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.util.Base64
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import hires.vppdangngoan.vthiresaudio.core.common.SavedQueueStore

data class PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val currentIndex: Int = -1,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleEnabled: Boolean = false,
    val currentTitle: String? = null,
    val currentArtist: String? = null,
    val queue: List<QueueEntry> = emptyList(),
    val artworkData: ByteArray? = null,
    val currentUri: String? = null,
    val codec: String? = null,
    val bitrate: Int? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val fileSize: Long? = null,
    val sourceLabel: String? = null,
    val transportLabel: String? = null,
    val outputDevice: String? = null,
    val isBuffering: Boolean = false,
    val errorMessage: String? = null,
    val aac128Requested: Boolean = false,
)

data class PlaybackProgress(
    val positionMs: Long = 0,
    val durationMs: Long = 0
)

data class QueueEntry(val index: Int, val mediaId: String, val title: String?, val artist: String?, val entryId: String = "$index:$mediaId")

private data class TrackPresentation(
    val uri: String,
    val title: String,
    val artist: String?,
    val sourceType: String?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val fileSize: Long?,
    val durationMs: Long?,
    val artwork: ByteArray?,
)

private sealed interface PendingQueueRequest {
    data class Direct(val items: List<MediaItem>, val startIndex: Int) : PendingQueueRequest
    data class Library(val sourceType: String, val selectedUri: String, val shuffle: Boolean, val quality: String = "all", val query: String = "", val sort: String = "title") : PendingQueueRequest
    data object Clear : PendingQueueRequest
    data object Preparing : PendingQueueRequest
}

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackController(context: Context, externalScope: CoroutineScope? = null) {
    private val appContext = context.applicationContext
    private val ownsScope = externalScope == null
    private val scope = externalScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistence = appContext.getSharedPreferences("playback_state", Context.MODE_PRIVATE)
    private var restoreAttempted = false
    private var lastMetadataUri: String? = null
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()
    private val _sleepTimer = MutableStateFlow(SleepTimerState())
    val sleepTimer: StateFlow<SleepTimerState> = _sleepTimer.asStateFlow()
    private var controller: MediaController? = null
    private var pendingQueue: PendingQueueRequest? = null
    private var pendingPlay = false
    private var connectionJob: Job
    private var progressJob: Job? = null
    private var metadataJob: Job? = null
    private var queueBuildJob: Job? = null
    private var queueSnapshotJob: Job? = null
    private var queuePersistenceJob: Job? = null
    private var queueRequestId = 0L
    private var queueAutoplay = false
    private var cachedQueueSignature = ""
    private var cachedQueueEntries: List<QueueEntry> = emptyList()
    private var released = false
    private var cachedTrackUri: String? = null
    private var cachedArtworkData: ByteArray? = null
    private var cachedCodec: String? = null
    private var cachedBitrate: Int? = null
    private var cachedSampleRate: Int? = null
    private var cachedBitDepth: Int? = null
    private var cachedFileSize: Long? = null
    private var cachedDurationMs: Long? = null
    private var cachedSourceLabel: String? = null
    private var cachedSourceType: String? = null
    private var cachedTitle: String? = null
    private var cachedArtist: String? = null
    private var cachedOutputDevice: String? = null
    private var lastOutputCheckAt = 0L
    private var clientError: String? = null
    private var fastProgressHolders = 0
    private val vietnamese get() = hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.isVietnamese(appContext)

    /** Screens that animate lyrics hold this; the seek bar alone does not need 10 updates a second. */
    fun acquireFastProgress() { fastProgressHolders++ }
    fun releaseFastProgress() { fastProgressHolders = (fastProgressHolders - 1).coerceAtLeast(0) }

    init {
        connectionJob = connect()
    }

    private fun connect(delayMs: Long = 0L): Job {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        return scope.launch {
            try {
                if (delayMs > 0) delay(delayMs)
                controller = connectWithRetry(appContext, token, ::handleDisconnected) { extras -> _sleepTimer.value = SleepTimerState.from(extras) }.also {
                _sleepTimer.value = SleepTimerState.from(it.sessionExtras)
                it.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        // Metadata changes on every transition; only the timeline can change queue rows.
                        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) {
                            cachedQueueSignature = ""
                            queueSnapshotJob?.cancel()
                            queueSnapshotJob = scope.launch { delay(180); publish(player) }
                            publish(player, includeQueue = false)
                        } else publish(player, includeQueue = false)
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        clientError = null
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        // No throwable here: HTTP exception text may carry the stream URL (token + salt).
                        // DiagnosticLog below redacts URLs and credentials.
                        android.util.Log.e("VTPlayback", "Playback failed (${error.errorCodeName}) for ${it.currentMediaItem?.mediaId}")
                        DiagnosticLog.record(appContext, "playback", error)
                        publish(it)
                    }
                })
                publish(it)
                restoreQueue(it)
                val request = pendingQueue
                pendingQueue = null
                when (request) {
                    is PendingQueueRequest.Direct -> applyQueueSafely(it, request.items, request.startIndex)
                    is PendingQueueRequest.Library -> sendLibraryQueue(it, request.sourceType, request.selectedUri, request.shuffle, pendingPlay, request.quality, request.query, request.sort)
                    PendingQueueRequest.Clear -> it.clearMediaItems()
                    PendingQueueRequest.Preparing -> Unit
                    null -> Unit
                }
                if (pendingPlay && request !is PendingQueueRequest.Library) it.play()
                pendingPlay = false
                progressJob?.cancel()
                progressJob = scope.launch {
                    _progress.subscriptionCount.distinctUntilChangedBy { count -> count > 0 }
                        .collectLatest { observerCount ->
                            val observed = observerCount > 0
                            while (isActive) {
                                // Karaoke needs 100 ms only while a visible player or lyric screen holds it.
                                // New subscribers immediately receive a fresh position. Player events
                                // still publish paused seeks; the 5 s maintenance persists playback.
                                if (observed && it.isPlaying) publishProgress(it)
                                if (it.currentMediaItem != null &&
                                    android.os.SystemClock.elapsedRealtime() - lastOutputCheckAt >= 5_000L
                                ) publish(it)
                                delay(progressTickMs(observed, it.isPlaying, fastProgressHolders > 0))
                            }
                        }
                }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("VTPlayback", "Could not connect to PlaybackService", error)
                DiagnosticLog.record(appContext, "playback-service", error)
                reportError(error.message ?: hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể kết nối dịch vụ phát nhạc", "Cannot connect to the playback service"))
            }
        }
    }

    /** Without this the UI would keep sending commands to a dead session until the app restarts. */
    private fun handleDisconnected(lost: MediaController) {
        if (released || lost !== controller) return
        controller = null
        _sleepTimer.value = SleepTimerState()
        progressJob?.cancel()
        metadataJob?.cancel()
        lastMetadataUri = null
        cachedQueueSignature = ""
        restoreAttempted = false
        connectionJob = connect(delayMs = 1_000L)
    }

    private fun reconnectIfFailed() {
        if (controller == null && !released && connectionJob.isCompleted) connectionJob = connect()
    }

    fun playFromSearch(query: String, extras: android.os.Bundle?) {
        val requestId = beginQueueRequest()
        queueBuildJob = scope.launch {
            connectionJob.join()
            if (requestId != queueRequestId) return@launch
            val player = controller ?: return@launch
            // A session command, not setMediaItem: the controller would mask the queue with
            // the placeholder item before knowing whether the library has any match.
            val result = player.sendCustomCommand(
                androidx.media3.session.SessionCommand(VOICE_SEARCH_ACTION, android.os.Bundle.EMPTY),
                android.os.Bundle().apply { putString("query", query); putBundle("extras", extras) },
            ).await()
            if (requestId == queueRequestId && result.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) {
                reportError(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không tìm thấy bài hát phù hợp trong thư viện", "No matching song in the library"))
            }
        }
    }

    fun setQueue(items: List<MediaItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        beginQueueRequest()
        applyDirectQueue(items, startIndex)
    }

    /** Begin immediately at the tap, before any database/provider work can finish out of order. */
    fun playPreparedQueue(shuffle: Boolean = false, prepare: suspend () -> Pair<List<MediaItem>, Int>) {
        val requestId = beginQueueRequest()
        queueAutoplay = true
        if (controller == null) pendingQueue = PendingQueueRequest.Preparing
        queueBuildJob = scope.launch {
            try {
                val (items, startIndex) = withContext(Dispatchers.Default) { prepare() }
                ensureActive()
                if (requestId != queueRequestId) return@launch
                if (items.isEmpty()) {
                    if (pendingQueue == PendingQueueRequest.Preparing) pendingQueue = null
                    reportError(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể đọc bài hát đã chọn. Hãy kiểm tra quyền truy cập và nguồn nhạc.", "Cannot read the selected song. Check access permission and the music source."))
                    return@launch
                }
                applyDirectQueue(items, startIndex)
                // Only an explicit shuffle request changes the mode the user chose.
                if (shuffle) setShuffleEnabled(true)
                if (queueAutoplay) play()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (requestId == queueRequestId) {
                    if (pendingQueue == PendingQueueRequest.Preparing) pendingQueue = null
                    reportError(error.message ?: hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể chuẩn bị danh sách phát", "Could not prepare the queue"))
                }
            }
        }
    }

    private fun beginQueueRequest(): Long {
        reconnectIfFailed()
        queueBuildJob?.cancel()
        queueBuildJob = null
        queueRequestId++
        pendingPlay = false
        queueAutoplay = false
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(CANCEL_PENDING_QUEUE_ACTION, android.os.Bundle.EMPTY),
            android.os.Bundle.EMPTY,
        )
        return queueRequestId
    }

    private fun applyDirectQueue(items: List<MediaItem>, startIndex: Int) {
        clientError = null
        controller?.let {
            applyQueueSafely(it, items, startIndex)
        } ?: run { pendingQueue = PendingQueueRequest.Direct(items, startIndex.coerceIn(items.indices)) }
    }
    fun play() {
        reconnectIfFailed()
        queueAutoplay = true
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(CANCEL_PENDING_QUEUE_ACTION, android.os.Bundle.EMPTY),
            android.os.Bundle().apply { putBoolean("resume_autoplay", true) },
        )
        DiagnosticLog.record(appContext, "app-play", "UI requested play")
        controller?.play() ?: run { pendingPlay = true }
    }
    fun pause() {
        pendingPlay = false
        queueAutoplay = false
        controller?.sendCustomCommand(
            androidx.media3.session.SessionCommand(CANCEL_PENDING_QUEUE_ACTION, android.os.Bundle.EMPTY),
            android.os.Bundle().apply { putBoolean("cancel_autoplay", true) },
        )
        DiagnosticLog.record(appContext, "app-pause", "UI requested pause")
        controller?.pause()
    }
    fun setSleepTimerMinutes(minutes: Int) = sendSleepTimer("time", minutes)
    fun setSleepTimerSongs(songs: Int) = sendSleepTimer("songs", songs)
    fun cancelSleepTimer() = sendSleepTimer("cancel", 0)
    private fun sendSleepTimer(type: String, value: Int) {
        val player = controller ?: run { reportError(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Dịch vụ phát nhạc chưa kết nối", "Playback service is not connected")); return }
        scope.launch {
            try {
                val result = player.sendCustomCommand(
                    androidx.media3.session.SessionCommand(SLEEP_TIMER_ACTION, android.os.Bundle.EMPTY),
                    android.os.Bundle().apply { putString("sleep_type", type); putInt("sleep_value", value) }
                ).await()
                if (result.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) reportError(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể đặt hẹn giờ ngủ", "Could not apply sleep timer"))
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { reportError(error.message ?: hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể đặt hẹn giờ ngủ", "Could not apply sleep timer")) }
        }
    }
    fun reportError(message: String) {
        clientError = message
        _snapshot.value = _snapshot.value.copy(errorMessage = message)
    }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.seekToPreviousMediaItem() }
    fun setRepeatMode(mode: Int) { controller?.repeatMode = mode }
    fun setShuffleEnabled(enabled: Boolean) { controller?.shuffleModeEnabled = enabled }
    fun moveQueueItem(from: Int, to: Int) { controller?.moveMediaItem(from, to) }
    fun removeQueueItem(index: Int) { controller?.removeMediaItem(index) }
    fun removeQueueEntry(entryId: String) {
        val player = controller ?: return
        val index = (0 until player.mediaItemCount).firstOrNull {
            player.getMediaItemAt(it).mediaMetadata.extras?.getString(QUEUE_ENTRY_ID) == entryId
        } ?: return
        player.removeMediaItem(index)
    }
    fun clearQueue() {
        beginQueueRequest()
        pendingPlay = false
        controller?.clearMediaItems() ?: run { pendingQueue = PendingQueueRequest.Clear }
        clearSavedQueue()
    }
    fun clearPlayedQueueItems() {
        controller?.let { player ->
            if (player.currentMediaItemIndex > 0) player.removeMediaItems(0, player.currentMediaItemIndex)
        }
    }
    /** Inserts an item directly after the current item without interrupting playback. */
    fun playNext(item: MediaItem) {
        controller?.let { player ->
            if (player.mediaItemCount == 0) {
                player.setMediaItem(item.withQueueIdentity(fresh = true))
                player.prepare()
            } else {
                player.addMediaItem((player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount), item.withQueueIdentity(fresh = true))
            }
        }
    }
    /**
     * Inserts [items] after the current item, in order, as one queue change. One change per
     * item re-sent the whole queue to every controller each time, which froze large playlists.
     */
    fun playNext(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val fresh = items.map { it.withQueueIdentity(fresh = true) }
        controller?.let { player ->
            if (player.mediaItemCount == 0) {
                player.setMediaItems(fresh)
                player.prepare()
            } else {
                player.addMediaItems((player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount), fresh)
            }
        }
    }

    /**
     * Removes every queue entry whose media ID is in [mediaIds], reading the live queue (the
     * published snapshot can lag behind it) and removing each run of adjacent entries at once.
     */
    fun removeQueueItemsByMediaId(mediaIds: Set<String>) {
        val player = controller ?: return
        if (mediaIds.isEmpty()) return
        var index = player.mediaItemCount - 1
        while (index >= 0) {
            if (player.getMediaItemAt(index).mediaId !in mediaIds) { index--; continue }
            val end = index + 1
            while (index > 0 && player.getMediaItemAt(index - 1).mediaId in mediaIds) index--
            player.removeMediaItems(index, end)
            index--
        }
    }

    /** Appends an item to the active queue without changing the current track. */
    fun addToQueue(item: MediaItem) = addToQueue(listOf(item))

    /** One queue change for all [items], for the reason given at [playNext]. */
    fun addToQueue(items: List<MediaItem>) {
        if (items.isEmpty()) return
        val fresh = items.map { it.withQueueIdentity(fresh = true) }
        controller?.let { player ->
            if (player.mediaItemCount == 0) {
                player.setMediaItems(fresh)
                player.prepare()
            } else {
                player.addMediaItems(fresh)
            }
        }
    }
    fun skipToQueueItem(index: Int) { 
        controller?.seekToDefaultPosition(index)
        controller?.play()
    }

    fun playLibraryQueue(sourceType: String, selectedUri: String, shuffle: Boolean = false, quality: String = "all", query: String = "", sort: String = "title") {
        beginQueueRequest()
        controller?.let { sendLibraryQueue(it, sourceType, selectedUri, shuffle, quality = quality, query = query, sort = sort) }
            ?: run {
                pendingQueue = PendingQueueRequest.Library(sourceType, selectedUri, shuffle, quality, query, sort)
                pendingPlay = true
            }
    }

    private fun sendLibraryQueue(player: MediaController, sourceType: String, selectedUri: String, shuffle: Boolean, startPlayback: Boolean = true, quality: String = "all", query: String = "", sort: String = "title") {
        val requestId = queueRequestId
        val result = player.sendCustomCommand(
            androidx.media3.session.SessionCommand(LIBRARY_QUEUE_ACTION, android.os.Bundle.EMPTY),
            android.os.Bundle().apply {
                putString("source_type", sourceType)
                putString("quality", quality)
                putString("query", query)
                putString("sort", sort)
                putString("selected_uri", selectedUri)
                putBoolean("shuffle", shuffle)
                putBoolean("start_playback", startPlayback)
            }
        )
        scope.launch {
            try {
                val response = result.await()
                if (requestId == queueRequestId && response.resultCode != androidx.media3.session.SessionResult.RESULT_SUCCESS) {
                    reportError(hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể áp dụng danh sách phát. Hãy chọn lại bài hát.", "Could not apply the queue. Please pick the song again."))
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (requestId == queueRequestId) reportError(error.message ?: hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không thể kết nối dịch vụ phát nhạc", "Cannot connect to the playback service"))
            }
        }
    }

    private fun applyQueueSafely(player: MediaController, items: List<MediaItem>, startIndex: Int) {
        if (items.isEmpty()) return
        val selected = startIndex.coerceIn(items.indices)
        runCatching {
            player.setMediaItems(items.map { it.withQueueIdentity(fresh = true) }, selected, 0L)
            player.prepare()
        }.recoverCatching {
            // A vendor MediaSession or Binder may reject a multi-item transaction.
            // Falling back to the selected song keeps the UI process alive.
            player.setMediaItem(items[selected].withQueueIdentity(fresh = true))
            player.prepare()
        }
    }

    fun release() {
        released = true
        connectionJob.cancel()
        queueSnapshotJob?.cancel()
        queuePersistenceJob?.cancel()
        progressJob?.cancel()
        metadataJob?.cancel()
        queueBuildJob?.cancel()
        controller?.release()
        controller = null
        if (ownsScope) scope.cancel()
    }

    private fun publish(player: Player, includeQueue: Boolean = true) {
        val currentItem = player.currentMediaItem
        val currentUri = currentItem?.mediaId
        if (currentUri != cachedTrackUri) {
            metadataJob?.cancel()
            cachedTrackUri = currentUri
            cachedArtworkData = currentItem?.mediaMetadata?.artworkData
            cachedCodec = null
            cachedBitrate = null
            cachedSampleRate = null
            cachedBitDepth = null
            cachedFileSize = null
            cachedDurationMs = null
            cachedSourceLabel = null
            cachedSourceType = null
            cachedTitle = null
            cachedArtist = null
            lastMetadataUri = null
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastOutputCheckAt >= 5_000L) {
            lastOutputCheckAt = now
            cachedOutputDevice = currentOutputDevice()
        }
        // Player events invalidate this cache on content/metadata changes. A current
        // index change alone must not rebuild and Base64-serialize the entire queue.
        val queueSignature = "${player.mediaItemCount}:${if (player.mediaItemCount > 0) player.getMediaItemAt(0).mediaId else ""}:${if (player.mediaItemCount > 0) player.getMediaItemAt(player.mediaItemCount - 1).mediaId else ""}"
        val queueChanged = (includeQueue || player.mediaItemCount == 0) && queueSignature != cachedQueueSignature
        val previouslyHadQueue = cachedQueueEntries.isNotEmpty()
        if (queueChanged) {
            cachedQueueSignature = queueSignature
            cachedQueueEntries = (0 until player.mediaItemCount).map { index ->
                val item = player.getMediaItemAt(index)
                QueueEntry(index, item.mediaId, item.mediaMetadata.title?.toString(), item.mediaMetadata.artist?.toString(), item.mediaMetadata.extras?.getString(QUEUE_ENTRY_ID) ?: "$index:${item.mediaId}")
            }
            queuePersistenceJob?.cancel()
            val entries = cachedQueueEntries
            if (entries.isNotEmpty()) queuePersistenceJob = scope.launch {
                withContext(Dispatchers.IO) { SavedQueueStore.write(appContext, entries.map { it.mediaId }) }
                // A clear that ran while the write was in flight must not be undone by it.
                if (cachedQueueEntries.isEmpty()) SavedQueueStore.clear(appContext)
            }
        }
        
        publishProgress(player)
        
        val newSnapshot = PlaybackSnapshot(
            aac128Requested = NavidromeStreamingSettings.aac128Requested(currentUri),
            isPlaying = player.isPlaying,
            currentIndex = player.currentMediaItemIndex,
            repeatMode = player.repeatMode,
            shuffleEnabled = player.shuffleModeEnabled,
            currentTitle = cachedTitle ?: player.currentMediaItem?.mediaMetadata?.title?.toString(),
            currentArtist = cachedArtist ?: player.currentMediaItem?.mediaMetadata?.artist?.toString(),
            queue = cachedQueueEntries,
            artworkData = cachedArtworkData ?: currentItem?.mediaMetadata?.artworkData,
            currentUri = currentUri,
            codec = cachedCodec,
            bitrate = cachedBitrate,
            sampleRate = cachedSampleRate,
            bitDepth = cachedBitDepth,
            fileSize = cachedFileSize,
            sourceLabel = cachedSourceLabel,
            transportLabel = currentUri?.let { NavidromeStreamingSettings.transportLabel(cachedSourceType, it, player.playbackState == Player.STATE_BUFFERING, vietnamese) },
            outputDevice = cachedOutputDevice,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            errorMessage = player.playerError?.let { PlaybackPresentation.friendlyError(it, currentUri, vietnamese) } ?: clientError,
        )
        
        if (_snapshot.value != newSnapshot) {
            _snapshot.value = newSnapshot
        }
        
        currentItem?.mediaId?.let { uri ->
            if (lastMetadataUri != uri) {
                lastMetadataUri = uri
                observeMetadata(player, uri)
            }
        }
        if (player.mediaItemCount == 0 && previouslyHadQueue) {
            // A timeline can become empty through removal of its last item,
            // not only through clearQueue(). Never restore those deleted entries.
            clearSavedQueue()
        }
    }

    private fun observeMetadata(player: Player, uri: String) {
        metadataJob?.cancel()
        metadataJob = scope.launch {
            try {
                val database = MusicDatabaseProvider.get(appContext)
                combine(database.trackDao().observeByUri(uri), database.artworkDao().observeForTrack(uri)) { track, art -> track to art }
                    .distinctUntilChangedBy { (track, art) ->
                        listOf(track?.sourceId, track?.title, track?.albumArtist, track?.artistName, track?.codec,
                            track?.bitrate, track?.sampleRate, track?.bitDepth, track?.fileSize, track?.durationMs,
                            art?.id, art?.updatedAt, art?.thumbnailPath, art?.filePath)
                    }.collectLatest { (track, art) ->
                        if (track == null) return@collectLatest
                        val metadata = withContext(Dispatchers.IO) {
                            TrackPresentation(
                                uri = track.uri, title = track.title, artist = track.artistName ?: track.albumArtist,
                                sourceType = database.musicSourceDao().findById(track.sourceId)?.type,
                                codec = track.codec, bitrate = track.bitrate, sampleRate = track.sampleRate,
                                bitDepth = track.bitDepth, fileSize = track.fileSize, durationMs = track.durationMs,
                                artwork = hires.vppdangngoan.vthiresaudio.core.database.ArtworkFileStore.thumbnailBytes(art),
                            )
                        }
                        if (cachedTrackUri != uri) return@collectLatest
                        cachedArtworkData = metadata.artwork ?: player.currentMediaItem?.mediaMetadata?.artworkData
                        cachedTitle = metadata.title
                        cachedArtist = metadata.artist
                        cachedCodec = metadata.codec
                        cachedBitrate = metadata.bitrate
                        cachedSampleRate = metadata.sampleRate
                        cachedBitDepth = metadata.bitDepth
                        cachedFileSize = metadata.fileSize
                        cachedDurationMs = metadata.durationMs
                        cachedSourceType = metadata.sourceType
                        cachedSourceLabel = PlaybackPresentation.sourceLabel(metadata.sourceType, metadata.uri, vietnamese)
                        _snapshot.value = _snapshot.value.copy(
                            currentTitle = metadata.title, currentArtist = metadata.artist,
                            codec = metadata.codec, bitrate = metadata.bitrate,
                            sampleRate = metadata.sampleRate, bitDepth = metadata.bitDepth,
                            fileSize = metadata.fileSize, sourceLabel = cachedSourceLabel,
                            transportLabel = NavidromeStreamingSettings.transportLabel(metadata.sourceType, uri, player.playbackState == Player.STATE_BUFFERING, vietnamese),
                            artworkData = cachedArtworkData,
                        )
                        val item = player.currentMediaItem
                        if (item != null && (item.mediaMetadata.title?.toString() != metadata.title || item.mediaMetadata.artist?.toString() != metadata.artist)) {
                            // Same URI/identity: update metadata without rebuilding the queue.
                            controller?.sendCustomCommand(
                                androidx.media3.session.SessionCommand("hires.vthiresaudio.action.UPDATE_METADATA", android.os.Bundle.EMPTY),
                                android.os.Bundle().apply { putString("uri", uri); putString("title", metadata.title); putString("artist", metadata.artist) },
                            )
                        }
                    }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (cachedTrackUri == uri) lastMetadataUri = null
                DiagnosticLog.record(appContext, "track-metadata", error)
            }
        }
    }

    private fun publishProgress(player: Player) {
        _progress.value = PlaybackProgress(
            positionMs = player.currentPosition,
            durationMs = player.duration.takeIf { it > 0 } ?: cachedDurationMs?.coerceAtLeast(0) ?: 0L,
        )
    }

    private suspend fun restoreQueue(player: MediaController) {
        if (restoreAttempted) return
        restoreAttempted = true
        if (pendingQueue != null || player.mediaItemCount > 0) return
        withContext(Dispatchers.IO) { hires.vppdangngoan.vthiresaudio.source.navidrome.upgradeCurrentNavidromeSource(appContext) }
        val storedIds = withContext(Dispatchers.IO) { SavedQueueStore.read(appContext) } ?: return
        val database = MusicDatabaseProvider.get(appContext)
        val restored = withContext(Dispatchers.IO) {
            val tracks = loadQueueTracks(storedIds) { ids -> database.trackDao().findByUris(ids) }
            tracks.mapNotNull { track -> runCatching {
                val id = track.uri
                track to MediaItem.Builder()
                    .setMediaId(id)
                    .setUri(resolvePlaybackUri(appContext, id))
                    .setMediaMetadata(
                        androidx.media3.common.MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artistName ?: track.albumArtist)
                            .build(),
                    )
                    .build()
            }.getOrNull() }
        }
        // A user selection or clear made while the database was loading wins.
        if (pendingQueue != null) return
        if (restored.size != storedIds.size) {
            withContext(Dispatchers.IO) { SavedQueueStore.write(appContext, restored.map { (track, _) -> track.uri }) }
        }
        if (restored.isNotEmpty() && player.mediaItemCount == 0) {
            val restoredUris = restored.mapTo(HashSet()) { (track, _) -> track.uri }
            val (savedIndex, savedPosition) = resolveSavedPosition(storedIds, PlaybackPositionStore.read(appContext), persistence.getInt("index", 0), persistence.getLong("position", 0L))
            val restoredIndex = restoredQueueIndex(storedIds, savedIndex, restoredUris, restored.size)
            val duration = restored[restoredIndex].first.durationMs ?: Long.MAX_VALUE
            val position = savedPosition.coerceIn(0L, duration)
            player.setMediaItems(restored.map { it.second.withQueueIdentity() }, restoredIndex, position)
            player.prepare()
        } else if (restored.isEmpty() && storedIds.isNotEmpty()) {
            clearSavedQueue()
        }
    }

    private fun clearSavedQueue() {
        SavedQueueStore.clear(appContext)
        persistence.edit().remove("index").remove("position").apply()
    }

    private companion object {
        const val LIBRARY_QUEUE_ACTION = "hires.vthiresaudio.action.PLAY_LIBRARY_QUEUE"
        const val SLEEP_TIMER_ACTION = "hires.vthiresaudio.action.SLEEP_TIMER"
        const val CANCEL_PENDING_QUEUE_ACTION = "hires.vthiresaudio.action.CANCEL_PENDING_QUEUE"
        const val VOICE_SEARCH_ACTION = "hires.vthiresaudio.action.VOICE_SEARCH"
    }

    private fun currentOutputDevice(): String? {
        val audioManager = appContext.getSystemService(AudioManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            audioManager.activePlaybackConfigurations.firstOrNull()?.audioDeviceInfo?.let { return formatOutputDevice(it) }
        }
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC }
            .minByOrNull { when (it.type) {
                android.media.AudioDeviceInfo.TYPE_USB_DEVICE, android.media.AudioDeviceInfo.TYPE_USB_HEADSET -> 0
                android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 1
                android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_BLE_HEADSET -> 2
                android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 3
                else -> 4
            } }
            ?.let(::formatOutputDevice)
    }

    private fun formatOutputDevice(device: android.media.AudioDeviceInfo): String {
        val name = device.productName?.toString()?.trim().orEmpty().ifBlank { hires.vppdangngoan.vthiresaudio.core.common.AppLanguage.text(appContext, "Không rõ thiết bị", "Unknown device") }
        return PlaybackPresentation.outputDeviceLabel(device.type, name, vietnamese)
    }
}

internal fun progressTickMs(observed: Boolean, playing: Boolean, fast: Boolean): Long = when {
    !observed -> 5_000L
    !playing -> 1_000L
    fast -> 100L
    else -> 250L
}

private suspend fun connectWithRetry(context: android.content.Context, token: SessionToken, onDisconnected: (MediaController) -> Unit, onExtras: (android.os.Bundle) -> Unit): MediaController {
    return retryPlaybackConnection(discard = { it: MediaController -> it.release() }) {
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) = onDisconnected(controller)
                override fun onExtrasChanged(controller: MediaController, extras: android.os.Bundle) = onExtras(extras)
            })
            .buildAsync()
        var acquired = false
        try { future.await().also { acquired = true } }
        finally { if (!acquired) MediaController.releaseFuture(future) }
    }
}
