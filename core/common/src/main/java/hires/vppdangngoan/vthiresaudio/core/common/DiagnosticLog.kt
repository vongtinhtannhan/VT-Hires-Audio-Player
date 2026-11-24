package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

object DiagnosticLog {
    private const val PREFS = "diagnostic_events"
    private const val KEY = "events"
    private const val MAX_CHARS = 12_000
    private const val MAX_ENTRIES = 80
    // Coalesces bursts into one SharedPreferences rewrite; read() always sees the in-memory list.
    private const val PERSIST_DELAY_MS = 2_000L
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "diagnostic-log").apply { isDaemon = true }
    }
    private val queued = AtomicInteger()
    // Accessed only on worker. Reads and clears use the same queue as writes.
    private var entries: List<String>? = null
    private var persistenceScheduled = false
    private var generation = 0L

    fun record(context: Context, source: String, error: Throwable) =
        record(context, source, error.message.orEmpty().ifBlank { error.javaClass.simpleName })

    fun record(context: Context, source: String, message: String) {
        if (queued.incrementAndGet() > 160) { queued.decrementAndGet(); return }
        val app = context.applicationContext
        val timestamp = System.currentTimeMillis()
        // Bound retained caller input as well as stored output during error storms.
        val boundedSource = source.take(80)
        val boundedMessage = message.take(2_000)
        worker.execute {
            try {
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
                val line = "$stamp [${sanitize(boundedSource)}] ${sanitize(boundedMessage).take(300)}"
                entries = bounded(load(app) + line)
                if (!persistenceScheduled) {
                    persistenceScheduled = true
                    val scheduledGeneration = generation
                    worker.schedule({
                        if (scheduledGeneration == generation) {
                            persistenceScheduled = false
                            persist(app)
                        }
                    }, PERSIST_DELAY_MS, TimeUnit.MILLISECONDS)
                }
            } finally { queued.decrementAndGet() }
        }
    }

    fun read(context: Context): String = worker.submit<String> {
        load(context.applicationContext).joinToString("\n")
    }.get()

    fun clear(context: Context) {
        val app = context.applicationContext
        worker.submit {
            generation++
            persistenceScheduled = false
            entries = emptyList()
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
        }.get()
    }

    private fun load(context: Context): List<String> = entries ?: bounded(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
            .lines().filter(String::isNotBlank).map(::sanitize),
    ).also { entries = it }

    private fun persist(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, load(context).joinToString("\n")).apply()
    }

    private fun bounded(lines: List<String>): List<String> {
        val result = lines.takeLast(MAX_ENTRIES).toMutableList()
        var chars = result.sumOf(String::length) + (result.size - 1).coerceAtLeast(0)
        while (chars > MAX_CHARS && result.size > 1) chars -= result.removeAt(0).length + 1
        return result.map { it.take(MAX_CHARS) }
    }

    // Compiled once: sanitize runs for every log line, including the player's chatty events.
    private val URL_PATTERN = Regex("(?i)https?://[^\\s]+")
    private val SCHEME_PATTERN = Regex("(?i)\\b(Bearer|Basic)\\s+[^\\s,;]+")
    private val AUTH_PATTERN = Regex("(?i)\\bauthorization[\\\"']?\\s*[:=][^\\r\\n]*")
    private val SECRET_PATTERN = Regex("(?i)\\b(password|passwd|token|secret|api[_-]?key)[\\\"']?\\s*[:=]\\s*(?:\\\"[^\\\"]*\\\"|'[^']*'|[^\\s,;]+)")

    internal fun sanitize(value: String): String = value
        .replace(URL_PATTERN, "[url]")
        .replace(SCHEME_PATTERN, "$1 [redacted]")
        .replace(AUTH_PATTERN, "authorization=[redacted]")
        .replace(SECRET_PATTERN, "$1=[redacted]")
        .replace('\n', ' ').replace('\r', ' ')
}
