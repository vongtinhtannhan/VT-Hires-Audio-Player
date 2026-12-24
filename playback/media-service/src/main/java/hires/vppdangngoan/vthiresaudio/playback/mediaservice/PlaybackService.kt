package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.os.Bundle

import androidx.media3.common.AudioAttributes
import hires.vppdangngoan.vthiresaudio.core.database.SongSort
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import androidx.media3.session.LibraryResult
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.google.common.util.concurrent.SettableFuture
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.Futures
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import hires.vppdangngoan.vthiresaudio.core.database.PlaybackHistoryEntity
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import hires.vppdangngoan.vthiresaudio.core.common.AppLanguage
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbExclusiveRenderersFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.os.Handler
import android.os.Looper
import android.media.AudioManager
import android.app.PendingIntent
import android.content.Intent

@UnstableApi
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var floatingLyrics: FloatingLyricsWindow? = null
    internal val eventNotifier by lazy { PlaybackEventNotifier(applicationContext) }
    private val audioEffects = AudioEffectsController()
    private var mediaLibrarySession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val listeningRule = ListeningRule()
    private lateinit var libraryCallback: AutoLibraryCallback
    private lateinit var historyWriter: PlaybackHistoryWriter
    private var historyToken = 0L
    private var historyPosition = 0L
    private var historyDuration = 0L
    private var lastHistoryWriteAt = 0L
    private var destroyed = false
    private val recovery = PlaybackRecovery()
    /** Bumped by every new song, pause or user command: older delayed recoveries then do nothing. */
    private var recoveryGeneration = 0L
    private var networkWaitGeneration = -1L
    private val stablePlayback = Runnable { recovery.onStablePlayback() }
    private var replayGainTags = ReplayGainTags()
    private val eqProcessor = hires.vppdangngoan.vthiresaudio.playback.nativeaudio.PcmEqualizer()
    private var lastUsbRouteStatus = ""
    private var lastUsbRouteCheckAt = 0L
    private var lastTransitionAt = 0L
    // A Media3 session may report PLAYING while Android leaves its AudioTrack in
    // PLAYER_STATE_IDLE (no routed output). Keep this strictly one-shot per media
    // transition: it is a renderer recovery, not a playback retry loop.
    private var audioSinkRecoveryAttempted = false
    private var queuePersisted = false
    private var queuePersistPending = false
    @Volatile private var queuePersistGeneration = 0L
    private val sleepCompletions = SleepCompletionCounter()
    private val sleepTimerHandler = Handler(Looper.getMainLooper())
    private var sleepEndsAtMs: Long? = null
    private var sleepFade = 1f
    private val sleepTimerStop = Runnable {
        if (!destroyed && ::player.isInitialized) {
            recoveryGeneration++
            if (::libraryCallback.isInitialized) libraryCallback.suppressAutoplay()
            player.pause()
            clearSleepTimer()
        }
    }
    private val sleepTick = object : Runnable {
        override fun run() {
            val remaining = (sleepEndsAtMs ?: return) - android.os.SystemClock.elapsedRealtime()
            if (remaining <= 0) { sleepTimerStop.run(); return }
            fadeForSleep(SleepFade.factor(remaining, isUsbHiFiEnabled()))
            sleepTimerHandler.postDelayed(this, if (remaining > SleepFade.DURATION_MS) remaining - SleepFade.DURATION_MS else SleepFade.STEP_MS)
        }
    }

    private fun isUsbHiFiEnabled() = getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE).getBoolean(UsbAudioPolicy.KEY_HIFI, false)

    private fun fadeForSleep(factor: Float) {
        if (sleepFade == factor) return
        sleepFade = factor
        applyReplayGain()
    }

    private fun startSleepTimer(type: String, value: Int) {
        clearSleepTimer()
        when (type) {
            "time" -> {
                sleepEndsAtMs = android.os.SystemClock.elapsedRealtime() + value.coerceIn(1, 24 * 60) * 60_000L
                sleepTick.run()
            }
            "songs" -> sleepCompletions.arm(value.coerceIn(1, 999))
        }
        publishSleepTimer()
    }

    private fun clearSleepTimer() {
        sleepTimerHandler.removeCallbacksAndMessages(null)
        sleepEndsAtMs = null
        sleepCompletions.cancel()
        // The player pauses on its own thread: raising the volume right away could be heard.
        if (sleepFade != 1f) sleepTimerHandler.postDelayed({ if (sleepEndsAtMs == null) fadeForSleep(1f) }, 300L)
        publishSleepTimer()
    }

    private fun publishSleepTimer() {
        if (destroyed || !::player.isInitialized) return
        // Stops exactly at the end of the last song, without a moment of the next one.
        player.pauseAtEndOfMediaItems = sleepCompletions.endsWithCurrentSong
        mediaLibrarySession?.setSessionExtras(SleepTimerState(sleepEndsAtMs, sleepCompletions.remaining.takeIf { it > 0 }).toBundle())
    }

    private fun countSongForSleep() {
        if (sleepCompletions.remaining == 0) return
        if (sleepCompletions.completed()) sleepTimerHandler.post(sleepTimerStop) else publishSleepTimer()
    }
    private val knownAudioDeviceIds = HashSet<Int>()
    private val usbAudioCallback = object : android.media.AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
            applyUsbAudioPolicy()
            // Registering replays every connected device; only a new one is worth announcing.
            addedDevices.filter { knownAudioDeviceIds.add(it.id) }.firstOrNull { isExternalAudio(it) }?.let { eventNotifier.show("audio-added", AppLanguage.text(applicationContext, "Thiết bị âm thanh đã kết nối", "Audio device connected"), it.productName.toString()) }
        }
        override fun onAudioDevicesRemoved(removedDevices: Array<out android.media.AudioDeviceInfo>) {
            applyUsbAudioPolicy()
            removedDevices.forEach { knownAudioDeviceIds.remove(it.id) }
            removedDevices.firstOrNull { isExternalAudio(it) }?.let { eventNotifier.show("audio-removed", AppLanguage.text(applicationContext, "Thiết bị âm thanh bị ngắt", "Audio device disconnected"), it.productName.toString()) }
        }
    }
    private val screenReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context, intent: android.content.Intent) {
            if (intent.action == android.content.Intent.ACTION_SCREEN_OFF && ::player.isInitialized && player.isPlaying) {
                DiagnosticLog.record(applicationContext, "screen-off", "playback continues")
            }
        }
    }
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null
    private var lastNetworkTransport: String? = null
    private val playerPreferenceListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == EqualizerPresets.KEY_ENABLED) {
            // Whether the equalizer processor is active is fixed when the sink is configured, so a
            // switch needs the current item to be re-prepared. Gain changes apply live.
            val wasActive = eqProcessor.isEnabled
            applyUsbAudioPolicy()
            if (wasActive != eqProcessor.isEnabled) restartForEqualizer()
        } else if (key == EqualizerPresets.KEY_PRESET || key == EqualizerPresets.KEY_GAINS) {
            // Slider drags write these keys continuously; only the equalizer needs to follow,
            // not the whole USB route policy.
            applyEqualizer()
        } else if (key == UsbAudioPolicy.KEY_HIFI || key == KEY_SKIP_SILENCE) applyUsbAudioPolicy()
        if (key == UsbAudioPolicy.KEY_HIFI || key == ReplayGain.KEY_MODE || key == ReplayGain.KEY_UNTAGGED_DB) applyReplayGain()
        if (key == UsbAudioPolicy.KEY_HIFI || key == UsbAudioPolicy.KEY_STRICT || key == UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA ||
            (key == NavidromeStreamingSettings.KEY_DATA_SAVER && ::player.isInitialized && player.currentMediaItem?.mediaId?.startsWith("navidrome://") == true)) {
            progressHandler.post {
                if (!destroyed && ::player.isInitialized) {
                    val resume = player.playWhenReady
                    val position = player.currentPosition
                    NavidromeStreamingSettings.clearResolution(player.currentMediaItem?.mediaId)
                    player.stop()
                    UsbAudioPolicy.clearLiveState(applicationContext)
                    player.seekTo(position)
                    player.prepare()
                    player.playWhenReady = resume
                    validateCurrentTrackForUsbHiFi()
                }
            }
        }
    }
    private val progressHandler = Handler(Looper.getMainLooper())
    private val progressTicker = object : Runnable {
        override fun run() {
            if (::player.isInitialized && player.isPlaying) {
                refreshUsbRouteWhilePlaying()
                savePlaybackPosition()
                val uri = player.currentMediaItem?.mediaId
                historyPosition = player.currentPosition.coerceAtLeast(0L)
                historyDuration = player.duration.coerceAtLeast(0L)
                // Every write re-runs each Flow observing playback_history. Pauses, seeks and
                // transitions write on their own, so this only bounds the loss after a crash.
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastHistoryWriteAt >= HISTORY_WRITE_INTERVAL_MS) {
                    lastHistoryWriteAt = now
                    historyWriter.progress(historyToken, historyPosition)
                }
                if (uri != null && listeningRule.shouldRecord(uri, historyPosition, historyDuration)) {
                    historyWriter.begin(historyToken, uri, System.currentTimeMillis(), historyPosition,
                        currentOutputName(getSystemService(AudioManager::class.java)))
                }
            }
            // Only wake while playing; onIsPlayingChanged(true) restarts it.
            if (::player.isInitialized && player.isPlaying) progressHandler.postDelayed(this, 5_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val database = MusicDatabaseProvider.get(applicationContext)
        val appContext = applicationContext
        historyWriter = PlaybackHistoryWriter(object : PlaybackHistoryWriter.Store {
            override suspend fun begin(uri: String, playedAt: Long, positionMs: Long, output: String?): Long? {
                val track = database.trackDao().findByUri(uri) ?: return null
                database.trackDao().recordPlay(track.id, playedAt)
                return database.playbackHistoryDao().insert(PlaybackHistoryEntity(
                    trackId = track.id, playedAt = playedAt, positionMs = positionMs,
                    completed = false, outputDevice = output,
                ))
            }
            override suspend fun progress(id: Long, positionMs: Long, completed: Boolean) {
                database.playbackHistoryDao().updateProgress(id, positionMs, completed)
            }
        }, onError = { DiagnosticLog.record(appContext, "playback-history", it) })
        val prefs = getSharedPreferences("player_prefs", android.content.Context.MODE_PRIVATE)
        // The first native PCM experiment provoked native RenderThread crashes on
        // Pixel 6 Pro. Do not leave a persisted beta flag able to re-enable it.
        if (prefs.getBoolean(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK, false)) {
            prefs.edit()
                .putBoolean(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK, false)
                .putString(UsbAudioPolicy.KEY_AAUDIO_STATUS, "AAudio PCM beta đã tạm dừng do crash native; đang dùng Media3 ổn định")
                .apply()
            DiagnosticLog.record(applicationContext, "aaudio-exclusive", "disabled after native crash safeguard")
        }
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(30_000)
            // An https:// stream must never be silently downgraded to http:// by a redirect.
            .setAllowCrossProtocolRedirects(false)
            .setUserAgent("VT-Hires-Audio/1.0")
        // DefaultHttpDataSource alone cannot open SAF/content:// or file:// URIs.
        // DefaultDataSource delegates local content to ContentDataSource/FileDataSource
        // and keeps the configured HTTP factory for Navidrome/WebDAV streams.
        val dataSourceFactory = PlaybackDataSource.Factory(this, DefaultDataSource.Factory(this, httpFactory))
        UsbAudioPolicy.clearLiveState(applicationContext)
        val playerBuilder = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, NavidromeExtractorsFactory()).setDataSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setRenderersFactory(UsbExclusiveRenderersFactory(
                context = this,
                enabled = {
                    prefs.getBoolean(UsbAudioPolicy.KEY_AAUDIO_QUEUE_BETA, false) &&
                        UsbAudioPolicy.status(applicationContext).let { it.enabled && it.connected } &&
                        !prefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false)
                },
                onStatus = { status ->
                    prefs.edit().putString(UsbAudioPolicy.KEY_AAUDIO_PLAYBACK_STATUS, status).apply()
                    UsbAudioPolicy.publishAaudioCallbackRoute(applicationContext, status)
                    DiagnosticLog.record(applicationContext, "aaudio-callback-beta", status)
                },
                hiFiEnabled = { prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false) },
                equalizer = eqProcessor,
                strict = { prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false) && prefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false) },
                onPcmState = { state ->
                    UsbAudioPolicy.publishPcmState(applicationContext, state)
                    if (state.verdict == hires.vppdangngoan.vthiresaudio.playback.nativeaudio.UsbPcmVerdict.BLOCKED) {
                        progressHandler.post {
                            if (!destroyed && ::player.isInitialized) {
                                player.pause()
                                eventNotifier.show("usb-strict", AppLanguage.text(applicationContext, "USB Hi-Fi Strict đã dừng", "USB Hi-Fi Strict stopped"), state.message)
                            }
                        }
                    }
                },
            ))
        player = playerBuilder.build()
        floatingLyrics = FloatingLyricsWindow(this, player)
        // There is no per-player volume control in the UI.  On some Android 17
        // builds MediaSession restoration can nevertheless leave the newly
        // created AudioTrack at gain -∞ dB: the position advances, but PCM is
        // submitted with volume 0.  Always start an owned playback session at
        // unity gain and repair that vendor-side reset when playback starts.
        player.volume = 1f
        applyEqualizer()
        prefs.registerOnSharedPreferenceChangeListener(playerPreferenceListener)
        player.repeatMode = prefs.getInt("repeat_mode", androidx.media3.common.Player.REPEAT_MODE_OFF)
        player.shuffleModeEnabled = prefs.getBoolean("shuffle_mode", false)
        getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS or AudioManager.GET_DEVICES_INPUTS).mapTo(knownAudioDeviceIds) { it.id }
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(usbAudioCallback, Handler(Looper.getMainLooper()))
        registerReceiver(screenReceiver, android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_OFF))
        registerNetworkCallback()
        applyUsbAudioPolicy()
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioEnabled(
                eventTime: AnalyticsListener.EventTime,
                decoderCounters: androidx.media3.exoplayer.DecoderCounters,
            ) {
                DiagnosticLog.record(applicationContext, "audio-renderer", "enabled")
            }

            override fun onAudioDecoderInitialized(
                eventTime: AnalyticsListener.EventTime,
                decoderName: String,
                initializedTimestampMs: Long,
                initializationDurationMs: Long,
            ) {
                DiagnosticLog.record(applicationContext, "audio-decoder", "initialized=$decoderName duration=${initializationDurationMs}ms")
            }

            override fun onAudioInputFormatChanged(
                eventTime: AnalyticsListener.EventTime,
                format: androidx.media3.common.Format,
                decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
            ) {
                DiagnosticLog.record(
                    applicationContext,
                    "audio-format",
                    "mime=${format.sampleMimeType} rate=${format.sampleRate} ch=${format.channelCount} pcm=${format.pcmEncoding}",
                )
            }

            override fun onAudioPositionAdvancing(
                eventTime: AnalyticsListener.EventTime,
                playoutStartSystemTimeMs: Long,
            ) {
                DiagnosticLog.record(applicationContext, "audio-renderer", "position advancing")
            }

            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig,
            ) {
                recordRenderedAudioFormat(audioTrackConfig)
            }

            override fun onAudioTrackReleased(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig,
            ) {
                DiagnosticLog.record(applicationContext, "audio-track", "released=$audioTrackConfig")
            }

            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long,
            ) {
                DiagnosticLog.record(applicationContext, "audio-underrun", "buffer=$bufferSize/${bufferSizeMs}ms sinceFeed=${elapsedSinceLastFeedMs}ms")
            }

            override fun onAudioSinkError(eventTime: AnalyticsListener.EventTime, audioSinkError: Exception) {
                DiagnosticLog.record(applicationContext, "audio-sink-error", audioSinkError)
            }

            override fun onAudioCodecError(eventTime: AnalyticsListener.EventTime, audioCodecError: Exception) {
                DiagnosticLog.record(applicationContext, "audio-codec-error", audioCodecError)
            }

            override fun onAudioDisabled(
                eventTime: AnalyticsListener.EventTime,
                decoderCounters: androidx.media3.exoplayer.DecoderCounters,
            ) {
                DiagnosticLog.record(applicationContext, "audio-renderer", "disabled")
                UsbAudioPolicy.clearLiveState(applicationContext, preserveBlocked = true)
            }
        })

        player.addListener(object : Player.Listener {
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                scheduleQueuePersist()
            }

            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                replayGainTags = ReplayGain.tagsFrom(tracks)
                applyReplayGain()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val now = System.currentTimeMillis()
                // A user skipping quickly is not a problem; only automatic back-to-back transitions are.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && lastTransitionAt > 0L && now - lastTransitionAt < 1_500L) {
                    eventNotifier.show("rapid-transition", AppLanguage.text(applicationContext, "Đang chuyển bài liên tục", "Tracks are skipping in quick succession"), AppLanguage.text(applicationContext, "Đã chuyển sang ${mediaItem?.mediaMetadata?.title ?: "bài tiếp theo"}; playback vẫn giữ hàng đợi.", "Now on ${mediaItem?.mediaMetadata?.title ?: "the next track"}; the queue is kept."), 5_000L)
                }
                lastTransitionAt = now
                player.setWakeMode(PlaybackPresentation.wakeMode(mediaItem?.mediaId))
                watchFavorite(mediaItem?.mediaId)
                savePlaybackPosition()
                DiagnosticLog.record(applicationContext, "media-transition", "reason=$reason id=${mediaItem?.mediaId} pos=${player.currentPosition}")
                val completed = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                finishActiveHistory(completed)
                historyToken++
                historyPosition = 0L
                historyDuration = 0L
                if (completed) countSongForSleep()
                listeningRule.reset(mediaItem?.mediaId)
                recoveryGeneration++
                audioSinkRecoveryAttempted = false
                validateCurrentTrackForUsbHiFi()
                // After an error the player is idle and a seek alone only changes the title.
                if (player.playbackState == Player.STATE_IDLE && player.playerError != null && player.playWhenReady) player.prepare()
            }

            
            override fun onRepeatModeChanged(repeatMode: Int) {
                getSharedPreferences("player_prefs", android.content.Context.MODE_PRIVATE).edit().putInt("repeat_mode", repeatMode).apply()
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                getSharedPreferences("player_prefs", android.content.Context.MODE_PRIVATE).edit().putBoolean("shuffle_mode", shuffleModeEnabled).apply()
                updateSessionButtons()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                DiagnosticLog.record(applicationContext, "state", "state=${playbackStateName(playbackState)} playWhenReady=${player.playWhenReady} isPlaying=${player.isPlaying} pos=${player.currentPosition} buffered=${player.bufferedPosition}")
                if (playbackState == Player.STATE_ENDED) {
                    snapshotHistoryPosition()
                    finishActiveHistory(true)
                    countSongForSleep()
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                // Media3 dispatches this before the transition callback. Capture the outgoing
                // position rather than letting a delayed database write read the next track.
                historyPosition = oldPosition.positionMs.coerceAtLeast(0L)
                historyWriter.progress(historyToken, historyPosition)
                savePlaybackPosition()
                DiagnosticLog.record(
                    applicationContext,
                    "position-discontinuity",
                    "reason=$reason old=${oldPosition.positionMs}@${oldPosition.mediaItemIndex} new=${newPosition.positionMs}@${newPosition.mediaItemIndex}",
                )
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                DiagnosticLog.record(applicationContext, "playWhenReady", "value=$playWhenReady reason=$reason isPlaying=${player.isPlaying} state=${playbackStateName(player.playbackState)} pos=${player.currentPosition}")
                if (!playWhenReady) {
                    recoveryGeneration++
                    snapshotHistoryPosition()
                    savePlaybackPosition()
                    historyWriter.progress(historyToken, historyPosition)
                    if (::libraryCallback.isInitialized) libraryCallback.suppressAutoplay()
                    if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                        finishActiveHistory(true)
                        clearSleepTimer()
                    }
                }
                // USER_REQUEST also represents a real pause from our UI,
                // notification or headset. A short time since play does not
                // distinguish it from a vendor issue; never undo this intent.
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                progressHandler.removeCallbacks(stablePlayback)
                if (isPlaying) progressHandler.postDelayed(stablePlayback, PlaybackRecovery.STABLE_PLAYBACK_MS)
                DiagnosticLog.record(applicationContext, "isPlaying", "value=$isPlaying playWhenReady=${player.playWhenReady} state=${playbackStateName(player.playbackState)} pos=${player.currentPosition}")
                if (isPlaying) {
                    progressHandler.removeCallbacks(progressTicker)
                    progressHandler.post(progressTicker)
                    DiagnosticLog.record(applicationContext, "audio-audit", "playerVolume=${player.volume} audioSession=${player.audioSessionId} route=$lastUsbRouteStatus")
                    ensureAudiblePlayerVolume("playback-start")
                    // AudioTrack is now live; this is the first reliable point to ask
                    // Android which output device it selected for our process.
                    progressHandler.postDelayed({
                        val route = UsbAudioPolicy.refreshRouteStatus(applicationContext)
                        lastUsbRouteStatus = route
                        lastUsbRouteCheckAt = System.currentTimeMillis()
                        DiagnosticLog.record(applicationContext, "usb-hifi-route", route)
                    }, 350L)
                    progressHandler.postDelayed({
                        recoverIdleAudioSinkIfNeeded()
                    }, 1_500L)
                }
            }

            override fun onVolumeChanged(volume: Float) {
                if (sleepFade == 1f) DiagnosticLog.record(applicationContext, "player-volume", "value=$volume")
                if (player.playWhenReady && volume <= 0.001f) {
                    ensureAudiblePlayerVolume("unexpected-zero")
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                DiagnosticLog.record(applicationContext, "playback-error", error)
                val item = player.currentMediaItem ?: return
                val failure = PlaybackFailure.of(error)
                val action = recovery.onError(item.mediaId, failure, wantsToPlay = player.playWhenReady, online = isOnline(),
                    hasNext = player.mediaItemCount > 1 && player.hasNextMediaItem())
                DiagnosticLog.record(applicationContext, "playback-recovery", "failure=$failure action=$action")
                val message = PlaybackPresentation.friendlyError(error, item.mediaId, AppLanguage.isVietnamese(applicationContext))
                when (action) {
                    is PlaybackRecovery.Action.Retry -> retryCurrentSong(action.delayMs)
                    PlaybackRecovery.Action.Skip -> {
                        eventNotifier.show("playback-skipped", AppLanguage.text(applicationContext, "Đã bỏ qua bài không phát được", "Skipped a song that cannot play"),
                            listOfNotNull(item.mediaMetadata.title, message).joinToString(": "), 5_000L)
                        player.seekToNextMediaItem() // onMediaItemTransition prepares it
                    }
                    PlaybackRecovery.Action.WaitForNetwork -> {
                        networkWaitGeneration = ++recoveryGeneration
                        recovery.waitForNetwork(android.os.SystemClock.elapsedRealtime())
                        eventNotifier.show("playback-error", AppLanguage.text(applicationContext, "Đang chờ kết nối mạng", "Waiting for the network"), message, 5_000L)
                    }
                    PlaybackRecovery.Action.Stop ->
                        eventNotifier.show("playback-error", AppLanguage.text(applicationContext, "Không thể phát bài hát", "Cannot play this song"), message, 5_000L)
                }
            }
        })
        // Not a NavController deep link: with NEW_TASK that restarts the whole task on every tap.
        val sessionIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(PlaybackPresentation.EXTRA_OPEN_NOW_PLAYING, true)
        }?.let { PendingIntent.getActivity(this, 1001, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
        libraryCallback = AutoLibraryCallback(applicationContext, this)
        mediaLibrarySession = MediaLibrarySession.Builder(this, player, libraryCallback)
            .apply { if (sessionIntent != null) setSessionActivity(sessionIntent) }
            .build()
        watchFavorite(player.currentMediaItem?.mediaId)
        if (player.isPlaying) progressHandler.post(progressTicker)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaLibrarySession

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        if (!player.playWhenReady) stopSelf() else eventNotifier.show("task-removed", AppLanguage.text(applicationContext, "Playback đang chạy nền", "Playing in the background"), AppLanguage.text(applicationContext, "Android đã đóng giao diện app; dịch vụ phát vẫn tiếp tục.", "The app window was closed; playback continues."), 60_000L)
        super.onTaskRemoved(rootIntent)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        floatingLyrics?.onConfigurationChanged()
    }

    override fun onDestroy() {
        destroyed = true
        if (::player.isInitialized) {
            savePlaybackPosition()
            if (queuePersistPending) {
                val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.filter(String::isNotEmpty)
                if (ids.isNotEmpty() || queuePersisted) hires.vppdangngoan.vthiresaudio.core.common.SavedQueueStore.write(applicationContext, ids)
            }
        }
        floatingLyrics?.close()
        floatingLyrics = null
        snapshotHistoryPosition()
        finishActiveHistory(false)
        if (::historyWriter.isInitialized) historyWriter.close()
        sleepTimerHandler.removeCallbacksAndMessages(null)
        sleepCompletions.cancel()
        progressHandler.removeCallbacksAndMessages(null)
        mediaLibrarySession?.release()
        if (::libraryCallback.isInitialized) libraryCallback.release()
        progressHandler.removeCallbacks(progressTicker)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(usbAudioCallback)
        runCatching { unregisterReceiver(screenReceiver) }
        networkCallback?.let { runCatching { getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        getSharedPreferences("player_prefs", android.content.Context.MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(playerPreferenceListener)
        serviceScope.cancel()
        audioEffects.release()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }

    private fun isOnline(): Boolean =
        getSystemService(android.net.ConnectivityManager::class.java)?.activeNetwork != null

    private fun retryCurrentSong(delayMs: Long) {
        val generation = ++recoveryGeneration
        progressHandler.postDelayed({
            // The position survives an error, so preparing continues where the song stopped.
            if (!destroyed && generation == recoveryGeneration && player.playWhenReady) player.prepare()
        }, delayMs)
    }

    private fun resumeAfterNetworkReturn() {
        if (destroyed || !::player.isInitialized || networkWaitGeneration != recoveryGeneration) return
        if (!player.playWhenReady || player.playerError == null || !isOnline()) return
        if (!recovery.takeNetworkWait(android.os.SystemClock.elapsedRealtime())) return
        DiagnosticLog.record(applicationContext, "playback-recovery", "network returned, resuming at ${player.currentPosition}")
        player.prepare()
    }

    private fun registerNetworkCallback() {
        val manager = getSystemService(android.net.ConnectivityManager::class.java) ?: return
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                val transport = manager.getNetworkCapabilities(network)?.let { caps ->
                    when {
                        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "4G/5G"
                        else -> AppLanguage.text(applicationContext, "mạng khác", "other network")
                    }
                } ?: AppLanguage.text(applicationContext, "mạng", "network")
                val previous = lastNetworkTransport
                lastNetworkTransport = transport
                // Give DNS and routing a moment; a failure after this has its own retries.
                progressHandler.postDelayed({ resumeAfterNetworkReturn() }, 1_000L)
                if (previous != null && previous != transport) eventNotifier.show("network-switch", AppLanguage.text(applicationContext, "Đã chuyển mạng", "Network changed"), AppLanguage.text(applicationContext, "$previous → $transport. Playback remote sẽ tiếp tục thử kết nối.", "$previous → $transport. Remote playback will keep reconnecting."))
            }
            override fun onLost(network: android.net.Network) {
                // Wi-Fi/cellular handovers lose the network briefly, and local playback does not care.
                progressHandler.postDelayed({
                    if (destroyed || !::player.isInitialized || manager.activeNetwork != null) return@postDelayed
                    val id = player.currentMediaItem?.mediaId.orEmpty()
                    if (id.startsWith("smb://") || id.startsWith("webdav://") || id.startsWith("navidrome://")) {
                        eventNotifier.show("network-lost", AppLanguage.text(applicationContext, "Mất kết nối mạng", "Network lost"), AppLanguage.text(applicationContext, "Playback remote sẽ thử kết nối lại khi mạng sẵn sàng.", "Remote playback will reconnect when the network is back."))
                    }
                }, 4_000L)
            }
        }
        runCatching { manager.registerDefaultNetworkCallback(callback); networkCallback = callback }
    }

    private fun isExternalAudio(device: android.media.AudioDeviceInfo): Boolean = device.type in setOf(
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
        android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER,
        android.media.AudioDeviceInfo.TYPE_USB_DEVICE,
        android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    )

    /**
     * The queue is saved here, not only by the UI's controller: Android Auto, voice requests and
     * playback that continues after the app's task is closed change the queue with no UI alive.
     * Writes are debounced because a library queue is appended in batches.
     */
    private fun scheduleQueuePersist() {
        queuePersistPending = true
        progressHandler.removeCallbacks(queuePersister)
        progressHandler.postDelayed(queuePersister, QUEUE_PERSIST_DELAY_MS)
    }

    private val queuePersister = Runnable {
        queuePersistPending = false
        if (destroyed || !::player.isInitialized) return@Runnable
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.filter(String::isNotEmpty)
        // An empty timeline at startup is "not restored yet", not "the user cleared the queue".
        if (ids.isEmpty() && !queuePersisted) return@Runnable
        queuePersisted = ids.isNotEmpty()
        val generation = ++queuePersistGeneration
        serviceScope.launch {
            if (generation != queuePersistGeneration) return@launch
            hires.vppdangngoan.vthiresaudio.core.common.SavedQueueStore.write(applicationContext, ids)
        }
        savePlaybackPosition()
    }

    private fun savePlaybackPosition() {
        val uri = player.currentMediaItem?.mediaId ?: return
        PlaybackPositionStore.save(applicationContext, SavedPosition(uri, player.currentMediaItemIndex, player.currentPosition.coerceAtLeast(0L)))
    }

    private fun snapshotHistoryPosition() {
        if (!::player.isInitialized) return
        historyPosition = player.currentPosition.coerceAtLeast(0L)
        historyDuration = player.duration.coerceAtLeast(0L)
    }

    private fun finishActiveHistory(forceCompleted: Boolean) {
        if (!::historyWriter.isInitialized) return
        historyWriter.progress(historyToken, historyPosition,
            forceCompleted || (historyDuration > 0 && historyPosition >= historyDuration * 9 / 10), finish = true)
    }

    private fun currentOutputName(audioManager: AudioManager): String? {
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            audioManager.activePlaybackConfigurations
                .firstOrNull()
                ?.audioDeviceInfo
                ?.productName
                ?.toString()
                ?.takeIf(String::isNotBlank)
                ?.let { return it }
        }
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .firstOrNull { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC }
            ?.productName
            ?.toString()
    }

    private fun playbackStateName(state: Int): String = when (state) {
        Player.STATE_IDLE -> "IDLE"
        Player.STATE_BUFFERING -> "BUFFERING"
        Player.STATE_READY -> "READY"
        Player.STATE_ENDED -> "ENDED"
        else -> state.toString()
    }

    private fun applyUsbAudioPolicy() {
        if (!::player.isInitialized) return
        val status = UsbAudioPolicy.status(this)
        if (status.enabled) player.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
        player.skipSilenceEnabled = !status.enabled && getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE).getBoolean(KEY_SKIP_SILENCE, false)
        if (status.enabled && !status.connected && getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE).getBoolean(UsbAudioPolicy.KEY_STRICT, false)) {
            player.pause()
            player.stop()
            UsbAudioPolicy.clearLiveState(applicationContext)
        }
        if (status.enabled && status.connected) {
            player.setPreferredAudioDevice(UsbAudioPolicy.selectedUsbDevice(this))
            audioEffects.release() // EQ changes samples, so it is disabled in USB Hi-Fi mode.
            DiagnosticLog.record(this, "usb-hifi", "enabled route=${status.name} rates=${status.sampleRates.joinToString()}")
        } else {
            player.setPreferredAudioDevice(null)
            DiagnosticLog.record(this, "usb-hifi", if (status.enabled) "USB DAC unavailable" else "disabled")
        }
        applyEqualizer()
        lastUsbRouteStatus = UsbAudioPolicy.refreshRouteStatus(this)
        lastUsbRouteCheckAt = System.currentTimeMillis()
    }

    /**
     * Device callbacks catch physical connect/disconnect. This additional check
     * catches Android policy changes while music is already playing (for
     * example a Bluetooth route taking priority) and keeps the UI truthful.
     */
    private fun refreshUsbRouteWhilePlaying() {
        val now = System.currentTimeMillis()
        if (now - lastUsbRouteCheckAt < 10_000L) return
        lastUsbRouteCheckAt = now
        val status = UsbAudioPolicy.status(this)
        if (!status.enabled) return
        val route = UsbAudioPolicy.refreshRouteStatus(this)
        if (route != lastUsbRouteStatus) {
            DiagnosticLog.record(this, "usb-hifi-route-change", "$lastUsbRouteStatus -> $route")
            lastUsbRouteStatus = route
        }
    }

    /**
     * Android 17 occasionally keeps the Media3-created AudioTrack idle after a
     * service restore. The player clock then continues from buffered samples but
     * the track has no output device and therefore produces no sound. Re-seeking
     * once recreates the sink and is safe because the buffer is already ready.
     */
    private fun recoverIdleAudioSinkIfNeeded() {
        if (getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE).getBoolean(UsbAudioPolicy.KEY_HIFI, false)) return
        if (android.os.Build.VERSION.SDK_INT < 31) return
        if (!::player.isInitialized || audioSinkRecoveryAttempted || !player.isPlaying) return
        val audioManager = getSystemService(AudioManager::class.java)
        // AudioPlaybackConfiguration does not expose the client UID/session to
        // normal apps on every API level. With audio focus owned by this service,
        // a routed USAGE_MEDIA configuration is the safest public signal that the
        // sink has actually started.
        val activeTrack = audioManager.activePlaybackConfigurations.any { configuration ->
            configuration.audioAttributes.usage == C.USAGE_MEDIA &&
                configuration.audioDeviceInfo != null
        }
        if (activeTrack) {
            DiagnosticLog.record(applicationContext, "audio-sink-health", "AudioTrack started and routed")
            return
        }
        audioSinkRecoveryAttempted = true
        val position = player.currentPosition.coerceAtLeast(0L)
        DiagnosticLog.record(
            applicationContext,
            "audio-sink-recovery",
            "Media3 PLAYING but Android AudioTrack idle/unrouted; recreating sink at ${position}ms",
        )
        runCatching {
            player.seekTo(position)
            player.prepare()
            player.play()
        }.onFailure { error ->
            DiagnosticLog.record(applicationContext, "audio-sink-recovery-error", error)
        }
    }

    private fun validateCurrentTrackForUsbHiFi() {
        if (!::player.isInitialized) return
        val uri = player.currentMediaItem?.mediaId ?: return
        serviceScope.launch {
            val track = MusicDatabaseProvider.get(applicationContext).trackDao().findByUri(uri)
            progressHandler.post {
                if (!destroyed && player.currentMediaItem?.mediaId == uri) {
                    val validation = UsbAudioPolicy.validateTrack(applicationContext, track?.sampleRate, track?.channels)
                    val directStatus = UsbAudioPolicy.checkDirectPcmSupport(applicationContext, track?.sampleRate, track?.channels, track?.bitDepth)
                    DiagnosticLog.record(applicationContext, "usb-hifi-format", validation.summary)
                    DiagnosticLog.record(applicationContext, "usb-hifi-direct", directStatus)
                }
            }
            // Strict is enforced synchronously at the sink, before writing PCM.
        }
    }

    private fun recordRenderedAudioFormat(config: AudioSink.AudioTrackConfig) {
        val uri = player.currentMediaItem?.mediaId
        val rendered = "AudioTrack: ${config.sampleRate} Hz · ${UsbAudioPolicy.pcmEncodingLabel(config.encoding)} · mask 0x${config.channelConfig.toString(16)}${if (config.offload) " · offload" else ""}"
        serviceScope.launch {
            val track = uri?.let { MusicDatabaseProvider.get(applicationContext).trackDao().findByUri(it) }
            val sourceRate = track?.sampleRate
            val verdict = when {
                sourceRate == null || sourceRate <= 0 -> "không có sample rate nguồn để đối chiếu"
                sourceRate == config.sampleRate -> "đầu vào AudioTrack khớp sample rate nguồn"
                else -> "CẢNH BÁO: nguồn ${sourceRate} Hz → AudioTrack ${config.sampleRate} Hz"
            }
            val message = "$rendered · $verdict"
            progressHandler.post {
                if (!destroyed && player.currentMediaItem?.mediaId == uri) {
                    getSharedPreferences(UsbAudioPolicy.PREFS, android.content.Context.MODE_PRIVATE)
                        .edit().putString(UsbAudioPolicy.KEY_RENDER_STATUS, message).apply()
                }
            }
            DiagnosticLog.record(applicationContext, "usb-hifi-render", message)
        }
    }

    /**
     * Applies ReplayGain through the player volume. USB Hi-Fi is bit-perfect, and its sink pauses
     * output when the volume is not exactly 1.0, so gain is never applied while it is enabled.
     */
    private fun applyReplayGain() {
        if (!::player.isInitialized || destroyed) return
        val prefs = getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE)
        val mode = if (prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false)) ReplayGainMode.OFF
        else ReplayGainMode.from(prefs.getString(ReplayGain.KEY_MODE, null))
        val gain = ReplayGain.volumeFor(mode, replayGainTags, prefs.getInt(ReplayGain.KEY_UNTAGGED_DB, 0))
        val fade = if (prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false)) 1f else sleepFade
        val volume = if (fade == 1f) gain else (gain * fade).coerceAtLeast(MIN_FADE_VOLUME)
        if (player.volume != volume) {
            player.volume = volume
            if (fade == 1f) DiagnosticLog.record(applicationContext, "replaygain", "mode=${mode.key} volume=${"%.3f".format(volume)} tagged=${!replayGainTags.isEmpty}")
        }
    }

    /**
     * The 10-band equalizer runs in our own audio processor (it replaced the 5-band system Equalizer).
     * It is bypassed while USB Hi-Fi is on, because it changes the samples.
     */
    private fun applyEqualizer() {
        val prefs = getSharedPreferences(UsbAudioPolicy.PREFS, MODE_PRIVATE)
        val enabled = !prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false) && prefs.getBoolean(EqualizerPresets.KEY_ENABLED, false)
        val gains = EqualizerPresets.gainsFor(prefs.getString(EqualizerPresets.KEY_PRESET, "flat"), prefs.getString(EqualizerPresets.KEY_GAINS, null))
        eqProcessor.update(EqualizerPresets.settings(enabled, gains))
        audioEffects.release()
    }

    private fun restartForEqualizer() {
        progressHandler.post {
            if (destroyed || !::player.isInitialized || player.currentMediaItem == null) return@post
            val resume = player.playWhenReady
            val position = player.currentPosition
            player.stop()
            player.seekTo(position)
            player.prepare()
            player.playWhenReady = resume
        }
    }

    private fun ensureAudiblePlayerVolume(reason: String) {
        if (!::player.isInitialized || player.volume > 0.001f) return
        player.volume = 1f
        DiagnosticLog.record(applicationContext, "player-volume", "restored to 1.0 ($reason)")
    }


    private var favoriteJob: kotlinx.coroutines.Job? = null
    private var currentIsFavorite = false

    /** Follows the playing song's favourite flag, wherever it is changed, for the heart button. */
    private fun watchFavorite(mediaId: String?) {
        favoriteJob?.cancel()
        currentIsFavorite = false
        updateSessionButtons()
        if (mediaId.isNullOrEmpty()) return
        favoriteJob = serviceScope.launch(Dispatchers.Main) {
            MusicDatabaseProvider.get(applicationContext).trackDao().observeByUri(mediaId).map { it?.isFavorite == true }.distinctUntilChanged()
                .collect { currentIsFavorite = it; updateSessionButtons() }
        }
    }

    /** Heart and shuffle for Android Auto; the media notification shows them too. */
    private fun updateSessionButtons() {
        val session = mediaLibrarySession ?: return
        session.setMediaButtonPreferences(sessionButtons(applicationContext, currentIsFavorite, player.shuffleModeEnabled, FAVORITE_ACTION, SHUFFLE_ACTION))
    }

    private fun isAutomotiveController(packageName: String): Boolean =
        packageName in AUTOMOTIVE_CONTROLLERS || packageName.startsWith("android.car") ||
            packageName.startsWith("com.google.android.projection.") || packageName.startsWith("com.google.android.carassistant")

    private class AutoLibraryCallback(private val context: android.content.Context, private val service: PlaybackService) : MediaLibrarySession.Callback {
        private val rawExecutor = Executors.newSingleThreadExecutor()
        private val executor = MoreExecutors.listeningDecorator(rawExecutor)
        private val mainHandler = Handler(Looper.getMainLooper())
        private val queueGate = QueueRequestGate()
        private var pendingQueueResult: SettableFuture<SessionResult>? = null
        private val rootChildrenLimits = java.util.concurrent.ConcurrentHashMap<String, Int>()
        private val browsed = BrowsedLists()
        fun suppressAutoplay() = queueGate.suppressAutoplay()
        private fun invalidateQueue() {
            queueGate.invalidate()
            pendingQueueResult?.set(SessionResult(SessionError.ERROR_INVALID_STATE))
            pendingQueueResult = null
        }
        fun release() {
            invalidateQueue()
            mainHandler.removeCallbacksAndMessages(null)
            rawExecutor.shutdownNow()
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> {
            return executor.submit<List<MediaItem>> {
                runBlocking {
                    // Voice requests ("play X on VT Hires") arrive with an empty media ID
                    // and the spoken text in requestMetadata; expand them to library tracks.
                    val requestedItems = mediaItems.flatMap { item ->
                        val query = item.requestMetadata.searchQuery
                        if (item.mediaId.isNotEmpty() || query == null) listOf(item)
                        else voiceSearch(query, item.requestMetadata.extras).map { MediaItem.Builder().setMediaId(it.uri).build() }
                    }
                    // Resolving to nothing would replace the queue with an empty one.
                    require(requestedItems.isNotEmpty() || mediaItems.isEmpty()) { "No library match for the voice request" }
                    val canonicalItems = requestedItems.map { item ->
                        if (item.mediaId.startsWith("navidrome://")) {
                            val id = hires.vppdangngoan.vthiresaudio.source.navidrome.canonicalNavidromeUri(context, item.mediaId)
                            item.buildUpon().setMediaId(id).build()
                        } else item
                    }
                    resolveLibraryMediaItems(MusicDatabaseProvider.get(context), canonicalItems) { track ->
                        artworkUri(track, controller.packageName)
                    }
                }
            }
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            invalidateQueue()
            // The app's own controller always sends the queue it means; car hosts send the tapped song only.
            val tapped = mediaItems.singleOrNull()?.takeIf { it.mediaId.isNotEmpty() && controller.packageName != context.packageName }
            val place = tapped?.let { browsed.locate(controller.packageName, it.mediaId) }
                ?: return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            return executor.submit<MediaSession.MediaItemsWithStartPosition> {
                val database = MusicDatabaseProvider.get(context)
                val queue = runBlocking { browsedQueue(database, place, tapped.mediaId) }
                if (queue != null) MediaSession.MediaItemsWithStartPosition(queue.first.map { trackItem(it, controller.packageName) }, queue.second, startPositionMs)
                else MediaSession.MediaItemsWithStartPosition(
                    runBlocking { resolveLibraryMediaItems(database, listOf(tapped)) { track -> artworkUri(track, controller.packageName) } }, 0, startPositionMs)
            }
        }

        private suspend fun voiceSearch(query: String, extras: Bundle?): List<hires.vppdangngoan.vthiresaudio.core.database.TrackEntity> {
            val dao = MusicDatabaseProvider.get(context).libraryDao()
            // Assistant also sends structured title/artist; they match better than the full phrase.
            val terms = listOfNotNull(
                extras?.getString(android.provider.MediaStore.EXTRA_MEDIA_TITLE),
                extras?.getString(android.provider.MediaStore.EXTRA_MEDIA_ARTIST),
                query,
            ).map(String::trim).filter(String::isNotEmpty).distinct()
            // An empty query means "play some music".
            if (terms.isEmpty()) return dao.getSongsPage(VOICE_QUEUE_LIMIT, 0)
            for (term in terms) {
                val tracks = dao.searchLibraryPage(term, VOICE_QUEUE_LIMIT, 0)
                if (tracks.isNotEmpty()) return tracks
            }
            DiagnosticLog.record(context, "android-auto-voice", "no match for \"$query\"")
            return emptyList()
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            invalidateQueue()
            return executor.submit<MediaSession.MediaItemsWithStartPosition> {
                // Same snapshot PlaybackController.restoreQueue reads, so a car can resume
                // without the app UI ever having started.
                val prefs = context.getSharedPreferences("playback_state", android.content.Context.MODE_PRIVATE)
                val storedIds = hires.vppdangngoan.vthiresaudio.core.common.SavedQueueStore.read(context).orEmpty()
                val trackDao = MusicDatabaseProvider.get(context).trackDao()
                val tracks = runBlocking { loadQueueTracks(storedIds) { ids -> trackDao.findByUris(ids) } }
                if (tracks.isEmpty()) throw UnsupportedOperationException("No saved queue to resume")
                val (savedIndex, savedPosition) = resolveSavedPosition(storedIds, PlaybackPositionStore.read(context), prefs.getInt("index", 0), prefs.getLong("position", 0L))
                val index = restoredQueueIndex(storedIds, savedIndex, tracks.mapTo(HashSet()) { it.uri }, tracks.size)
                val position = savedPosition.coerceIn(0L, tracks[index].durationMs ?: Long.MAX_VALUE)
                MediaSession.MediaItemsWithStartPosition(tracks.map { trackItem(it, controller.packageName) }, index, position)
            }
        }

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            DiagnosticLog.record(context, "media-controller", "connected package=${controller.packageName} uid=${controller.uid}")
            if (service.isAutomotiveController(controller.packageName)) {
                service.eventNotifier.show("android-auto",
                    AppLanguage.text(context, "Android Auto đã kết nối", "Android Auto connected"),
                    AppLanguage.text(context, "Đang điều khiển playback từ màn hình ô tô.", "Playback is being controlled from the car display."), 30_000L)
            }
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().apply {
                if (canBrowse(controller)) {
                    add(SessionCommand(FAVORITE_ACTION, Bundle()))
                    add(SessionCommand(SHUFFLE_ACTION, Bundle()))
                }
                if (controller.packageName == context.packageName) {
                    add(SessionCommand(SLEEP_TIMER_ACTION, Bundle()))
                    add(SessionCommand(LIBRARY_QUEUE_ACTION, Bundle()))
                    add(SessionCommand(CANCEL_PENDING_QUEUE_ACTION, Bundle()))
                    add(SessionCommand(UPDATE_METADATA_ACTION, Bundle()))
                    add(SessionCommand(VOICE_SEARCH_ACTION, Bundle()))
                }
            }.build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        @Suppress("DEPRECATION")
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommand: Int,
        ): Int {
            DiagnosticLog.record(
                context,
                "player-command",
                "package=${controller.packageName} uid=${controller.uid} command=${playerCommand} (${playerCommandName(playerCommand)})",
            )
            if (playerCommand == Player.COMMAND_PLAY_PAUSE || playerCommand == Player.COMMAND_STOP) service.recoveryGeneration++
            if (playerCommand in USER_START_COMMANDS) service.recovery.onUserRequest()
            if (queueGate.shouldInvalidateForCommand(playerCommand)) {
                invalidateQueue()
            }
            return SessionResult.RESULT_SUCCESS
        }

        override fun onDisconnected(session: MediaSession, controller: MediaSession.ControllerInfo) {
            DiagnosticLog.record(context, "media-controller", "disconnected package=${controller.packageName} uid=${controller.uid}")
            if (service.isAutomotiveController(controller.packageName)) {
                service.eventNotifier.show("android-auto",
                    AppLanguage.text(context, "Android Auto đã ngắt kết nối", "Android Auto disconnected"),
                    AppLanguage.text(context, "Playback trên thiết bị vẫn được giữ nếu còn audio focus.", "Playback on this device continues while it keeps audio focus."), 30_000L)
            }
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            val shared = customCommand.customAction == FAVORITE_ACTION || customCommand.customAction == SHUFFLE_ACTION
            if (controller.packageName != context.packageName && !(shared && canBrowse(controller))) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_PERMISSION_DENIED))
            }
            if (customCommand.customAction == SHUFFLE_ACTION) {
                session.player.shuffleModeEnabled = !session.player.shuffleModeEnabled
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == UPDATE_METADATA_ACTION) {
                val player = session.player
                val item = player.currentMediaItem
                if (item != null && item.mediaId == args.getString("uri")) {
                    player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setMediaMetadata(
                        item.mediaMetadata.buildUpon().setTitle(args.getString("title")).setArtist(args.getString("artist")).build()).build())
                }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == CANCEL_PENDING_QUEUE_ACTION) {
                if (args.getBoolean("resume_autoplay", false)) queueGate.allowAutoplay()
                else if (args.getBoolean("cancel_autoplay", false)) { service.recoveryGeneration++; suppressAutoplay() }
                else { service.recoveryGeneration++; invalidateQueue() }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == VOICE_SEARCH_ACTION) {
                val result = SettableFuture.create<SessionResult>()
                executor.execute {
                    try {
                        val tracks = runBlocking { voiceSearch(args.getString("query").orEmpty(), args.getBundle("extras")) }
                        if (tracks.isEmpty()) {
                            result.set(SessionResult(SessionError.ERROR_BAD_VALUE))
                            return@execute
                        }
                        val items = tracks.map { trackItem(it) }
                        mainHandler.post {
                            if (service.destroyed) result.set(SessionResult(SessionError.ERROR_INVALID_STATE))
                            else {
                                invalidateQueue()
                                session.player.setMediaItems(items)
                                session.player.prepare()
                                session.player.play()
                                result.set(SessionResult(SessionResult.RESULT_SUCCESS))
                            }
                        }
                    } catch (error: Exception) {
                        DiagnosticLog.record(context, "voice-search", error)
                        result.set(SessionResult(SessionError.ERROR_IO))
                    }
                }
                return result
            }
            if (customCommand.customAction == LIBRARY_QUEUE_ACTION) {
                val sourceType = args.getString("source_type").orEmpty().ifBlank { "all" }
                val selectedUri = args.getString("selected_uri").orEmpty()
                val quality = args.getString("quality").orEmpty().ifBlank { "all" }
                val query = args.getString("query").orEmpty()
                val shuffle = args.getBoolean("shuffle", false)
                val sort = SongSort.from(args.getString("sort"))
                val startPlayback = args.getBoolean("start_playback", true)
                invalidateQueue()
                val token = queueGate.begin(startPlayback)
                val result = SettableFuture.create<SessionResult>()
                pendingQueueResult = result
                executor.execute {
                    try {
                        val trackDao = MusicDatabaseProvider.get(context).trackDao()
                        val selected = runBlocking {
                            val first = if (selectedUri.isBlank() && !shuffle && sort != SongSort.TITLE) trackDao.sortedQueueSnapshot(sort, sourceType, quality, query).firstOrNull()?.uri else selectedUri
                            trackDao.queueStart(sourceType, quality, query, first.orEmpty(), shuffle)
                        }
                            ?: throw IllegalArgumentException("The selected song no longer matches the library filter")
                        val firstApplied = SettableFuture.create<Boolean>()
                        mainHandler.post {
                            if (!queueGate.isCurrent(token) || service.destroyed) firstApplied.set(false)
                            else try {
                                session.player.setMediaItem(trackItem(selected))
                                // Only an explicit shuffle request changes the mode the user chose.
                                if (shuffle) session.player.shuffleModeEnabled = true
                                session.player.prepare()
                                session.player.playWhenReady = queueGate.shouldPlay(token)
                                queueGate.markSeeded(token)
                                firstApplied.set(true)
                            } catch (error: Exception) { firstApplied.setException(error) }
                        }
                        if (!firstApplied.get()) {
                            result.set(SessionResult(SessionError.ERROR_INVALID_STATE))
                            return@execute
                        }
                        // A single lightweight SELECT avoids OFFSET races. The selected
                        // item is already preparing while the rest of the queue is built.
                        val snapshot = runBlocking { trackDao.sortedQueueSnapshot(sort, sourceType, quality, query) }
                        val ordered = libraryQueueRest(snapshot, selected, sort, picked = selectedUri.isNotBlank())
                        // The service shares the UI's main thread, and every timeline change
                        // is copied to the app's controller, the platform session (SystemUI,
                        // Bluetooth) and the saved queue. Adding a whole large library in
                        // 250-item batches made that work quadratic and froze the app or the
                        // phone, so the queue is capped and added in one change. Shuffle
                        // builds a SHUFFLE_QUEUE_SIZE sample of the whole filtered library.
                        val limit = (if (shuffle) SHUFFLE_QUEUE_SIZE else MAX_LIBRARY_QUEUE) - 1
                        val chosen = if (shuffle) ordered.shuffled().take(limit) else ordered.take(limit)
                        if (chosen.isNotEmpty() && queueGate.isCurrent(token)) {
                            val items = chosen.map { trackItem(it.entity()) }
                            mainHandler.post {
                                if (queueGate.isCurrent(token) && !service.destroyed) session.player.addMediaItems(items)
                            }
                        }
                        mainHandler.post {
                            result.set(SessionResult(if (queueGate.isCurrent(token)) SessionResult.RESULT_SUCCESS else SessionError.ERROR_INVALID_STATE))
                            if (pendingQueueResult === result) pendingQueueResult = null
                        }

                    } catch (error: Exception) {
                        DiagnosticLog.record(context, "library-queue", error)
                        result.set(SessionResult(SessionError.ERROR_IO))
                    }
                }
                return result
            }
            if (customCommand.customAction == SLEEP_TIMER_ACTION) {
                val type = args.getString("sleep_type").orEmpty()
                val value = args.getInt("sleep_value", 0)
                service.startSleepTimer(type, value)
                DiagnosticLog.record(context, "sleep-timer", "$type=$value")
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction != FAVORITE_ACTION) return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            // The heart button carries no song: it means the one playing.
            val mediaId = args.getString(MEDIA_ID) ?: session.player.currentMediaItem?.mediaId ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
            return executor.submit<SessionResult> {
                val database = MusicDatabaseProvider.get(context)
                runBlocking { database.trackDao().findByUri(mediaId)?.let { database.trackDao().setFavorite(it.id, !it.isFavorite) } }
                SessionResult(SessionResult.RESULT_SUCCESS)
            }
        }
        /**
         * The library (titles, file and share paths, listening history) is offered only to this app,
         * car hosts and controllers the system trusts (system UI, Bluetooth, apps holding
         * MEDIA_CONTENT_CONTROL). Any other installed app may still control playback.
         */
        private fun canBrowse(browser: MediaSession.ControllerInfo): Boolean =
            browser.packageName == context.packageName || service.isAutomotiveController(browser.packageName) ||
                browser.packageName in WEAR_CONTROLLERS || browser.isTrusted

        private fun <T : Any> denied(browser: MediaSession.ControllerInfo): ListenableFuture<LibraryResult<T>> {
            DiagnosticLog.record(context, "media-browse", "denied package=${browser.packageName}")
            return Futures.immediateFuture(LibraryResult.ofError<T>(SessionError.ERROR_PERMISSION_DENIED))
        }

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> {
            if (!canBrowse(browser)) return denied(browser)
            // Android Auto shows only a few root tabs and says how many in the root hints.
            val limit = params?.extras?.getInt(androidx.media3.session.MediaConstants.EXTRAS_KEY_ROOT_CHILDREN_LIMIT, 0) ?: 0
            if (limit > 0) rootChildrenLimits[browser.packageName] = limit else rootChildrenLimits.remove(browser.packageName)
            return Futures.immediateFuture(LibraryResult.ofItem(category(ROOT_ID, text("Nhạc", "Music")), params))
        }

        private fun text(vi: String, en: String) = AppLanguage.text(context, vi, en)

        /** Most-used first, so a host that caps root tabs keeps the useful ones. */
        private fun rootCategories() = listOf(
            category("songs", text("Bài hát", "Songs")),
            category("albums", text("Album", "Albums")),
            category("artists", text("Nghệ sĩ", "Artists")),
            category("playlists", text("Playlist", "Playlists")),
            category("favorites", text("Yêu thích", "Favorites")),
            category("history", text("Nghe gần đây", "Recently played")),
            category("quality:Hires", "Hi-Res"),
            category("quality:Lossless", "Lossless"),
            category("quality:Lossy", "Lossy"),
        )

        /** Root children for [browser]; anything past its tab limit moves into "More". */
        private fun rootChildren(browser: MediaSession.ControllerInfo): Pair<List<MediaItem>, List<MediaItem>> {
            val all = rootCategories()
            val limit = rootChildrenLimits[browser.packageName] ?: return all to emptyList()
            if (all.size <= limit) return all to emptyList()
            val visible = (limit - 1).coerceAtLeast(1)
            return (all.take(visible) + category(MORE_ID, text("Thêm", "More"))) to all.drop(visible)
        }

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            if (!canBrowse(browser)) return denied(browser)
            if (parentId == ROOT_ID || parentId == MORE_ID) {
                val (root, more) = rootChildren(browser)
                val categories = if (parentId == ROOT_ID) root else more
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(categories), params))
            }
            return executor.submit<LibraryResult<ImmutableList<MediaItem>>> {
                try {
                    val database = MusicDatabaseProvider.get(context)
                    val dao = database.libraryDao()
                    val safePage = page.coerceAtLeast(0)
                    val safeSize = pageSize.coerceIn(1, 100)
                    val offset = safePage * safeSize
                    val items = when (parentId) {
                        "playlists" -> runBlocking { database.playlistDao().getPage(safeSize, offset) }
                            .map { playlist -> category("playlist:${playlist.id}", playlist.name) }
                        "albums" -> runBlocking {
                            val albums = database.trackDao().getAlbumsPage(safeSize, offset)
                            val details = dao.recentAlbumsById(albums.map { it.id }).associateBy { it.id }
                            albums.map { album ->
                                val detail = details[album.id]
                                category("album:${album.id}", album.title, detail?.artist, artworkUri(detail?.artworkId, browser.packageName))
                            }
                        }
                        "artists" -> runBlocking { database.trackDao().getArtistsPage(safeSize, offset) }
                            .map { artist -> category("artist:${artist.id}", artist.name) }
                        else -> {
                            val tracks = runBlocking { browsedTracks(database, parentId, safeSize, offset) }
                            browsed.remember(browser.packageName, parentId, offset, tracks.map { it.uri })
                            tracks.map { track -> trackItem(track, browser.packageName) }
                        }
                    }
                    LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
                } catch (error: Throwable) {
                    DiagnosticLog.record(context, "android-auto-browse", error)
                    // Trả kết quả lỗi thay vì throw: Future lỗi làm Android Auto liệt kê thất bại
                    // mà không thông tin; ofError cho client hiển thị trạng thái lỗi gracefully.
                    LibraryResult.ofError(SessionError.ERROR_IO)
                }
            }
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            if (!canBrowse(browser)) return denied(browser)
            if (mediaId == ROOT_ID) return Futures.immediateFuture(LibraryResult.ofItem(category(ROOT_ID, text("Nhạc", "Music")), null))
            if (mediaId == MORE_ID) return Futures.immediateFuture(LibraryResult.ofItem(category(MORE_ID, text("Thêm", "More")), null))
            rootCategories().firstOrNull { it.mediaId == mediaId }?.let { return Futures.immediateFuture(LibraryResult.ofItem(it, null)) }
            return executor.submit<LibraryResult<MediaItem>> {
                try {
                    val track = runBlocking { MusicDatabaseProvider.get(context).trackDao().findByUris(listOf(mediaId)).firstOrNull() }
                    if (track != null) LibraryResult.ofItem(trackItem(track, browser.packageName), null)
                    else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
                } catch (error: Throwable) {
                    DiagnosticLog.record(context, "android-auto-item", error)
                    LibraryResult.ofError(SessionError.ERROR_IO)
                }
            }
        }

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<Void>> {
            if (!canBrowse(browser)) return denied(browser)
            // Hosts only call onGetSearchResult after notifySearchResultChanged.
            executor.execute {
                val count = try {
                    if (query.isBlank()) 0
                    else runBlocking { MusicDatabaseProvider.get(context).libraryDao().searchLibraryPage(query, SEARCH_RESULT_LIMIT, 0).size }
                } catch (error: Throwable) {
                    DiagnosticLog.record(context, "android-auto-search", error)
                    0
                }
                mainHandler.post { if (!service.destroyed) session.notifySearchResultChanged(browser, query, count, params) }
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: MediaLibraryService.LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
            if (!canBrowse(browser)) denied(browser) else executor.submit<LibraryResult<ImmutableList<MediaItem>>> {
            try {
                if (query.isBlank()) return@submit LibraryResult.ofItemList(ImmutableList.of(), params)
                val safeSize = pageSize.coerceIn(1, SEARCH_RESULT_LIMIT)
                val offset = page.coerceAtLeast(0) * safeSize
                val tracks = runBlocking { browsedTracks(MusicDatabaseProvider.get(context), SEARCH_PARENT + query, safeSize, offset) }
                browsed.remember(browser.packageName, SEARCH_PARENT + query, offset, tracks.map { it.uri })
                val items = tracks.map { track -> trackItem(track, browser.packageName) }
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            } catch (error: Throwable) {
                DiagnosticLog.record(context, "android-auto-search", error)
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        private fun category(id: String, title: String, subtitle: String? = null, artwork: android.net.Uri? = null) = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setSubtitle(subtitle).setArtworkUri(artwork).setIsBrowsable(true).setIsPlayable(false).build()).build()

        /** Content URI for the track's cover, readable by [grantTo]. Now-playing art is loaded in-process by Media3. */
        private fun artworkUri(track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity, grantTo: String?): android.net.Uri? =
            artworkUri(track.artworkId, grantTo)

        private fun artworkUri(artworkId: Long?, grantTo: String?): android.net.Uri? {
            val uri = ArtworkProvider.uri(context, artworkId ?: return null)
            ArtworkProvider.grant(context, uri, listOfNotNull(grantTo))
            return uri
        }

        private fun trackItem(
            track: hires.vppdangngoan.vthiresaudio.core.database.TrackEntity,
            grantTo: String? = null,
        ): MediaItem {
            val format = listOfNotNull(
                track.codec?.uppercase(),
                track.bitDepth?.let { "${it}-bit" },
                track.sampleRate?.let { "${it / 1000f} kHz" },
            ).joinToString(" · ")
            return MediaItem.Builder()
                .setMediaId(track.uri)
                .setUri(track.uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artistName ?: track.albumArtist)
                        .setGenre(track.genre)
                        .setSubtitle(format.ifBlank { track.qualityCategory })
                        .setArtworkUri(artworkUri(track, grantTo))
                        .setIsPlayable(true)
                        .build(),
                )
                .build().withQueueIdentity()
        }

        private fun isRemoteUri(uri: String): Boolean =
            uri.startsWith("smb://", ignoreCase = true) || uri.startsWith("webdav://", ignoreCase = true)

        private fun playerCommandName(command: Int): String = when (command) {
            Player.COMMAND_PLAY_PAUSE -> "PLAY_PAUSE"
            Player.COMMAND_PREPARE -> "PREPARE"
            Player.COMMAND_STOP -> "STOP"
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM -> "SEEK"
            Player.COMMAND_SEEK_TO_NEXT -> "NEXT"
            Player.COMMAND_SEEK_TO_PREVIOUS -> "PREVIOUS"
            else -> "OTHER"
        }

        private companion object {
            const val CANCEL_PENDING_QUEUE_ACTION = "hires.vthiresaudio.action.CANCEL_PENDING_QUEUE"
            const val LIBRARY_QUEUE_ACTION = "hires.vthiresaudio.action.PLAY_LIBRARY_QUEUE"
            const val SLEEP_TIMER_ACTION = "hires.vthiresaudio.action.SLEEP_TIMER"
            const val MEDIA_ID = "media_id"
            val USER_START_COMMANDS = setOf(Player.COMMAND_PLAY_PAUSE, Player.COMMAND_SEEK_TO_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            const val UPDATE_METADATA_ACTION = "hires.vthiresaudio.action.UPDATE_METADATA"
            const val VOICE_SEARCH_ACTION = "hires.vthiresaudio.action.VOICE_SEARCH"
            const val MORE_ID = "more"
            const val SEARCH_RESULT_LIMIT = 100
            const val VOICE_QUEUE_LIMIT = 200
            /** Largest queue "Play all" / "Shuffle" builds from the library, selected song included. */
            const val MAX_LIBRARY_QUEUE = 3_000
            /** "Shuffle" in the library plays this many random songs, first one included. */
            const val SHUFFLE_QUEUE_SIZE = 688
            val WEAR_CONTROLLERS = setOf("com.google.android.wearable.app", "com.google.android.apps.wearables.maestro.companion")
        }
    }

    private companion object {
        const val FAVORITE_ACTION = "hires.vthiresaudio.action.TOGGLE_FAVORITE"
        const val SHUFFLE_ACTION = "hires.vthiresaudio.action.TOGGLE_SHUFFLE"
        const val ROOT_ID = "root"
        const val HISTORY_WRITE_INTERVAL_MS = 30_000L
        const val QUEUE_PERSIST_DELAY_MS = 1_000L
        val AUTOMOTIVE_CONTROLLERS = setOf(
            "com.google.android.projection.gearhead", "com.google.android.carassistant",
            "com.google.android.gms.car", "androidx.car.app.hosts",
        )
        const val KEY_SKIP_SILENCE = "silence_skipping_enabled"
    }

}

/** Above the level the service takes for a silent player and corrects. */
private const val MIN_FADE_VOLUME = .002f
