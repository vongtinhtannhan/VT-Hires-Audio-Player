package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.*
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*
import androidx.media3.common.Player
import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabaseProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

/** Owned by the existing playback foreground service. Never starts a second player/service. */
internal class FloatingLyricsWindow(private val context: Context, private val player: Player) : AutoCloseable {
    private val prefs = FloatingLyricsPreferences.preferences(context)
    private val offsets = context.getSharedPreferences("lyrics_offsets", Context.MODE_PRIVATE)
    private val wm = context.getSystemService(WindowManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lyricsJob: Job? = null
    private var root: LinearLayout? = null
    private var text: TextView? = null
    private var title: TextView? = null
    private var uri: String? = null
    private var source = ""
    private var lines = emptyList<FloatingLyricLine>()
    private var lastText: String? = null
    private var lastTitle: String? = null
    private var plainText: String? = null
    private var appliedStyle: FloatingLyricsStyle? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> handler.post { refresh() } }
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) { refresh() }
    }
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { refresh() }
    }
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        offsets.registerOnSharedPreferenceChangeListener(listener)
        player.addListener(playerListener)
        val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(screenReceiver, filter)
        refresh()
    }

    private fun refresh() {
        handler.removeCallbacks(ticker)
        if (prefs.all[FloatingLyricsPreferences.ENABLED] != true || !Settings.canDrawOverlays(context) ||
            !power.isInteractive || player.currentMediaItem == null || player.playbackState == Player.STATE_IDLE ||
            player.playbackState == Player.STATE_ENDED) {
            hide()
            lyricsJob?.cancel(); lyricsJob = null; uri = null
            return
        }
        val current = player.currentMediaItem?.mediaId
        if (current != uri) {
            uri = current; source = ""; lines = emptyList(); plainText = null; lastText = null
            lyricsJob?.cancel()
            lyricsJob = scope.launch {
                try {
                    MusicDatabaseProvider.get(context).lyricsDao().observeContent(current.orEmpty()).distinctUntilChanged().collectLatest { content ->
                        source = content.orEmpty()
                        val parsed = withContext(Dispatchers.Default) { FloatingLyricsText.parse(source) }
                        lines = parsed
                        plainText = if (parsed.none { it.timeMs != null }) parsed.joinToString("\n") { it.text }.takeIf { it.isNotBlank() } else null
                        lastText = null
                        refresh()
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { source = ""; lines = emptyList(); plainText = null; refresh() }
            }
        }
        if (root == null) createWindow()
        val style = FloatingLyricsPreferences.read(prefs)
        if (appliedStyle != style) {
            text?.setTextColor(Color.parseColor(style.color))
            text?.textSize = style.sizeSp.toFloat()
            root?.background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(((100 - style.transparency) * 255 / 100), 12, 14, 20))
            }
            appliedStyle = style
        }
        val currentTitle = player.mediaMetadata.title?.toString().orEmpty()
        if (currentTitle != lastTitle) { title?.text = currentTitle; lastTitle = currentTitle }
        val vi = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getBoolean("vietnamese", true)
        val offset = (offsets.all[current] as? Long) ?: 0L
        val value = (plainText ?: FloatingLyricsText.display(lines, player.currentPosition - offset))
            ?: if (source.isBlank()) { if (vi) "Bài hát chưa có lời" else "No lyrics for this track" }
            else if (vi) "♪ Chờ lời hát…" else "♪ Waiting for lyrics…"
        if (value != lastText) {
            text?.text = value; lastText = value
            (text?.parent as? ScrollView)?.scrollTo(0, 0)
        }
        if (player.isPlaying && root != null) handler.postDelayed(ticker, 250)
    }

    @Suppress("DEPRECATION", "ClickableViewAccessibility")
    private fun createWindow() {
        val vi = context.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getBoolean("vietnamese", true)
        val metrics = context.resources.displayMetrics
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(12))
        }
        val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        title = TextView(context).apply {
            textSize = 13f; setTextColor(Color.WHITE); maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            contentDescription = if (vi) "Kéo để di chuyển lyric" else "Drag to move lyrics"
        }
        header.addView(title, LinearLayout.LayoutParams(0, dp(48), 1f))
        header.addView(Button(context).apply {
            text = "×"; contentDescription = if (vi) "Đóng lyric nổi" else "Close floating lyrics"
            setOnClickListener { prefs.edit().putBoolean(FloatingLyricsPreferences.ENABLED, false).apply() }
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        view.addView(header)
        text = TextView(context).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(6)) }
        view.addView(ScrollView(context).apply {
            addView(text)
            // Bound long/plain lyrics and large fonts to a scrollable portion of the screen.
            layoutParams = LinearLayout.LayoutParams(-1, (metrics.heightPixels * .30f).toInt())
        })
        val layout = WindowManager.LayoutParams(
            minOf(dp(360), (metrics.widthPixels * .9f).toInt()), -2,
            if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "VT Floating Lyrics"
            gravity = Gravity.TOP or Gravity.LEFT
            x = prefs.getInt("floating_x", dp(12)).coerceIn(0, (metrics.widthPixels - width).coerceAtLeast(0))
            y = prefs.getInt("floating_y", metrics.heightPixels / 4).coerceIn(0, (metrics.heightPixels / 2))
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        title?.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.rawX; downY = event.rawY; startX = layout.x; startY = layout.y; true }
                MotionEvent.ACTION_MOVE -> {
                    layout.x = (startX + event.rawX - downX).toInt().coerceIn(0, (metrics.widthPixels - view.width).coerceAtLeast(0))
                    layout.y = (startY + event.rawY - downY).toInt().coerceIn(0, (metrics.heightPixels - view.height - dp(24)).coerceAtLeast(0))
                    runCatching { wm.updateViewLayout(view, layout) }.onFailure { hide() }; true
                }
                MotionEvent.ACTION_UP -> { prefs.edit().putInt("floating_x", layout.x).putInt("floating_y", layout.y).apply(); v.performClick(); true }
                else -> true
            }
        }
        try { wm.addView(view, layout); root = view }
        catch (_: RuntimeException) { root = null; text = null; title = null }
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()
    private fun hide() {
        root?.let { runCatching { wm.removeViewImmediate(it) } }
        root = null; text = null; title = null; lastText = null; lastTitle = null; appliedStyle = null
    }
    fun onConfigurationChanged() { hide(); refresh() }
    override fun close() {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        offsets.unregisterOnSharedPreferenceChangeListener(listener)
        player.removeListener(playerListener)
        context.unregisterReceiver(screenReceiver)
        scope.cancel(); handler.removeCallbacksAndMessages(null); hide()
    }
}

internal data class FloatingLyricLine(val timeMs: Long?, val text: String)
internal object FloatingLyricsText {
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    private val metadata = Regex("^\\[[a-zA-Z]+:.*]$")
    /** Enhanced LRC per-word tags carry no text of their own. */
    private val wordTag = Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>")
    fun parse(source: String): List<FloatingLyricLine> = source.lineSequence().flatMap { line ->
        val text = line.replace(stamp, "").replace(wordTag, "").trim()
        val times = stamp.findAll(line).toList()
        when {
            text.isBlank() || (times.isEmpty() && metadata.matches(text)) -> emptySequence()
            times.isEmpty() -> sequenceOf(FloatingLyricLine(null, text))
            else -> times.asSequence().map { m -> FloatingLyricLine(m.groupValues[1].toLong() * 60000 +
                m.groupValues[2].toLong() * 1000 + (m.groupValues[3].padEnd(3, '0').toLongOrNull() ?: 0), text) }
        }
    }.sortedWith(compareBy(nullsLast()) { it.timeMs }).toList()
    fun display(lines: List<FloatingLyricLine>, positionMs: Long): String? {
        if (lines.none { it.timeMs != null }) return lines.joinToString("\n") { it.text }.takeIf { it.isNotBlank() }
        return lines.lastOrNull { it.timeMs != null && it.timeMs <= positionMs }?.text
    }
}
