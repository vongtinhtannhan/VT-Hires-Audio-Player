package hires.vppdangngoan.vthiresaudio.feature.player

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackController
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackSnapshot
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.SleepTimerState
import kotlinx.coroutines.delay

/** The album cover: a spinning disc with visual effects on, a rounded square otherwise. */
@Composable
internal fun NowPlayingCover(artwork: Bitmap?, snapshot: PlaybackSnapshot, artistName: String?, albumTitle: String?, codec: String?, modifier: Modifier) {
    val visualMode = LocalContext.current.getSharedPreferences("app_preferences", android.content.Context.MODE_PRIVATE).getBoolean("visual_mode", false)
    val rotation = rememberCoverRotation(snapshot.isPlaying && visualMode)
    val shape = if (visualMode) CircleShape else RoundedCornerShape(24.dp)
    Box(
        modifier
            .then(if (visualMode) Modifier else Modifier.shadow(20.dp, shape, spotColor = Color.Black.copy(alpha = .55f)))
            .clip(shape)
            .graphicsLayer { rotationZ = rotation?.value ?: 0f }
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork == null) {
            FallbackCover(Modifier.fillMaxSize(), snapshot.currentTitle, artistName ?: snapshot.currentArtist, albumTitle, codec, compact = false)
            return@Box
        }
        Image(remember(artwork) { artwork.asImageBitmap() }, tr("Ảnh bìa album", "Album artwork"), Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (visualMode) {
            Box(Modifier.size(70.dp).clip(CircleShape).background(Color.Black.copy(alpha = .8f)))
            Box(Modifier.size(20.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background))
            val shine = Color.White.copy(alpha = .15f)
            Box(Modifier.fillMaxSize().background(Brush.sweepGradient(listOf(shine, Color.Transparent, shine, Color.Transparent, shine))))
        }
    }
}

/** Title, then artist and album as links to their pages. */
@Composable
internal fun NowPlayingTitle(title: String?, artist: String?, album: String?, compact: Boolean, onOpenCollection: ((String, String) -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title ?: tr("Chưa phát bài nào", "Nothing playing"), style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            color = scheme.onBackground, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            @Composable fun RowScope.link(text: String, kind: String) = Text(text, Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp))
                .clickable(enabled = onOpenCollection != null) { onOpenCollection?.invoke(kind, text) }.padding(horizontal = 4.dp, vertical = 2.dp),
                style = MaterialTheme.typography.titleMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!artist.isNullOrBlank()) link(artist, "artist")
            if (!artist.isNullOrBlank() && !album.isNullOrBlank()) Text("·", color = scheme.onSurfaceVariant)
            if (!album.isNullOrBlank()) link(album, "album")
        }
    }
}

/** Format of the song in one line, coloured by its quality. */
@Composable
internal fun QualityBadge(track: TrackEntity?, aac128: Boolean) {
    val quality = nowPlayingQuality(track?.qualityCategory, aac128)
    val color = when (quality) {
        "HI-RES" -> Color(0xFFF5C451)
        "LOSSLESS" -> Color(0xFF4FD1A5)
        else -> MaterialTheme.colorScheme.secondary
    }
    val shape = RoundedCornerShape(50)
    val text = if (aac128) "AAC 128 kbps · ${tr("Nguồn", "Source")}: ${formatLabel(track?.codec)}"
    else listOfNotNull(quality, formatLabel(track?.codec).takeIf { it != "—" }, shortSampleRate(track?.sampleRate).takeIf { it != "—" }, track?.bitDepth?.let { "$it bit" },
        track?.bitrate?.let { "$it kbps" }, track?.fileSize?.let(::formatBytes)).joinToString(" · ")
    if (text.isNotBlank()) Text(text, Modifier.clip(shape).background(color.copy(alpha = .14f)).border(1.dp, color.copy(alpha = .55f), shape).padding(horizontal = 12.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun NowPlayingTransport(snapshot: PlaybackSnapshot, controller: PlaybackController, compact: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val ready = snapshot.currentIndex >= 0
    val on = tr("Bật", "On")
    val off = tr("Tắt", "Off")
    @Composable fun toggle(icon: ImageVector, label: String, active: Boolean, state: String, click: () -> Unit) = IconButton(
        click, Modifier.size(48.dp).clip(CircleShape).background(if (active) scheme.primary.copy(alpha = .2f) else Color.Transparent).semantics { stateDescription = state },
    ) { Icon(icon, label, Modifier.size(26.dp), tint = if (active) scheme.primary else scheme.onSurfaceVariant) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        toggle(Icons.Outlined.Shuffle, tr("Trộn bài", "Shuffle"), snapshot.shuffleEnabled, if (snapshot.shuffleEnabled) on else off) { controller.setShuffleEnabled(!snapshot.shuffleEnabled) }
        IconButton(controller::previous, Modifier.size(56.dp), enabled = ready) { Icon(Icons.Outlined.SkipPrevious, tr("Bài trước", "Previous"), Modifier.size(38.dp), tint = scheme.onBackground) }
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val scale by animateFloatAsState(if (pressed) .88f else 1f, label = "play")
        IconButton(
            { if (snapshot.isPlaying) controller.pause() else controller.play() },
            Modifier.size(if (compact) 64.dp else 74.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape)
                .background(Brush.linearGradient(listOf(scheme.primary, scheme.tertiary))),
            enabled = ready, interactionSource = interaction,
        ) { Icon(if (snapshot.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, if (snapshot.isPlaying) tr("Tạm dừng", "Pause") else tr("Phát", "Play"), Modifier.size(if (compact) 36.dp else 42.dp), tint = scheme.onPrimary) }
        IconButton(controller::next, Modifier.size(56.dp), enabled = ready) { Icon(Icons.Outlined.SkipNext, tr("Bài sau", "Next"), Modifier.size(38.dp), tint = scheme.onBackground) }
        val one = snapshot.repeatMode == Player.REPEAT_MODE_ONE
        val repeating = snapshot.repeatMode != Player.REPEAT_MODE_OFF
        toggle(if (one) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat, tr("Lặp lại", "Repeat"), repeating, if (one) tr("Một bài", "One song") else if (repeating) tr("Cả danh sách", "Whole queue") else off) {
            controller.setRepeatMode(when (snapshot.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            })
        }
    }
}

/** Lyrics, queue, sleep timer, favourite and everything else, each with its name. */
@Composable
internal fun NowPlayingActions(
    lyricsEnabled: Boolean, queueEnabled: Boolean, sleep: SleepTimerState, isFavorite: Boolean, trackKnown: Boolean,
    onLyrics: () -> Unit, onQueue: () -> Unit, onSleep: () -> Unit, onFavorite: () -> Unit, onMore: () -> Unit,
) {
    @Composable fun RowScope.action(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color? = null, description: String = label, click: () -> Unit) {
        val color = (tint ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = if (enabled) 1f else .38f)
        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, role = Role.Button, onClick = click).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, description.takeIf { it != label }, Modifier.size(24.dp), tint = color)
            Text(label, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    val primary = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth()) {
        action(Icons.Outlined.Lyrics, tr("Lời", "Lyrics"), lyricsEnabled, click = onLyrics)
        action(Icons.AutoMirrored.Outlined.QueueMusic, tr("Hàng đợi", "Queue"), queueEnabled, click = onQueue)
        val left = sleepTimerLabel(sleep)
        val name = tr("Hẹn giờ", "Timer")
        action(Icons.Outlined.Bedtime, left ?: name, tint = primary.takeIf { left != null }, description = if (left != null) tr("Hẹn giờ ngủ", "Sleep timer") else name, click = onSleep)
        action(if (isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, tr("Yêu thích", "Favorite"), trackKnown, tint = Color(0xFFFF6B9A).takeIf { isFavorite },
            description = if (isFavorite) tr("Bỏ yêu thích", "Remove from favorites") else tr("Yêu thích", "Favorite"), click = onFavorite)
        action(Icons.Outlined.MoreVert, tr("Thêm", "More"), click = onMore)
    }
}

/** What is left on the sleep timer, updated every second; null when it is off. */
@Composable
internal fun sleepTimerLabel(sleep: SleepTimerState): String? {
    val remaining by produceState(sleep.remainingMs(SystemClock.elapsedRealtime()), sleep) {
        while (true) {
            value = sleep.remainingMs(SystemClock.elapsedRealtime())
            if (value == null || value == 0L) break
            delay(1_000L)
        }
    }
    remaining?.let { return formatTime(it + 999) }
    return when (val songs = sleep.songsLeft) {
        null -> null
        1 -> tr("Hết bài này", "End of song")
        else -> tr("$songs bài", "$songs songs")
    }
}
