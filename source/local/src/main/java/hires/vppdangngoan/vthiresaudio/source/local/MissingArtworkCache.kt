package hires.vppdangngoan.vthiresaudio.source.local

import android.content.Context
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Only successful, complete reads without artwork may enter this bounded retry cache. */
internal object MissingArtworkCache {
    private const val PREFS = "missing_artwork_v1"
    private const val PARSER_VERSION = 2
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "artwork-absence-cache").apply { isDaemon = true } }
    private var cache: ArtworkAbsenceEntries? = null
    private var pending = false

    @Synchronized
    fun contains(context: Context, uri: String, size: Long, modifiedAt: Long): Boolean =
        size > 0 && modifiedAt > 0 && entries(context).contains(key(uri, size, modifiedAt), System.currentTimeMillis())

    @Synchronized
    fun record(context: Context, uri: String, size: Long, modifiedAt: Long) {
        // Without a trustworthy file fingerprint, do not skip a future scan.
        if (size <= 0 || modifiedAt <= 0) return
        entries(context).record(key(uri, size, modifiedAt), System.currentTimeMillis())
        persistLater(context)
    }

    @Synchronized
    fun remove(context: Context, uri: String, size: Long, modifiedAt: Long) {
        if (entries(context).remove(key(uri, size, modifiedAt))) persistLater(context)
    }

    private fun entries(context: Context): ArtworkAbsenceEntries = cache ?: ArtworkAbsenceEntries().also { values ->
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.forEach { (key, value) ->
            if (value is Long) values.record(key, value)
        }
        cache = values
    }

    private fun persistLater(context: Context) {
        if (pending) return
        pending = true
        val app = context.applicationContext
        worker.schedule({
            synchronized(this) {
                pending = false
                val editor = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
                entries(app).snapshot(System.currentTimeMillis()).forEach { (key, time) -> editor.putLong(key, time) }
                editor.apply()
            }
        }, 250, TimeUnit.MILLISECONDS)
    }

    private fun key(uri: String, size: Long, modifiedAt: Long): String = MessageDigest.getInstance("SHA-256")
        .digest("$PARSER_VERSION\n$uri\n$size\n$modifiedAt".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}

/** Pure policy for expiration and bounded eviction; timestamps in the future are invalid. */
internal class ArtworkAbsenceEntries(private val capacity: Int = 2048, private val ttlMs: Long = 24 * 60 * 60 * 1000L) {
    private val values = linkedMapOf<String, Long>()
    fun contains(key: String, now: Long): Boolean = values[key]?.let { it <= now && now - it < ttlMs } == true
    fun record(key: String, now: Long) {
        values.remove(key)
        values[key] = now
        while (values.size > capacity) values.remove(values.keys.first())
    }
    fun remove(key: String): Boolean = values.remove(key) != null
    fun snapshot(now: Long): Map<String, Long> {
        values.entries.removeAll { it.value > now || now - it.value >= ttlMs }
        return values.toMap()
    }
}
