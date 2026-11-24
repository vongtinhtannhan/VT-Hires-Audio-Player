package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import android.util.Base64
import java.io.File

/**
 * Persists the playback queue as one URI per line in a private file.
 *
 * The queue used to be a single Base64 string in SharedPreferences. For a library queue of tens
 * of thousands of tracks that string was several MB: SharedPreferences loads the whole file at
 * open and rewrites all of it on every `apply()`. A plain file is only read on restore and is
 * replaced atomically. A legacy `playback_state/queue` value is migrated on first read.
 */
object SavedQueueStore {
    private const val FILE_NAME = "playback_queue.txt"
    private const val LEGACY_PREFS = "playback_state"
    private const val LEGACY_KEY = "queue"
    private val lock = Any()

    private fun file(context: Context) = File(context.applicationContext.noBackupFilesDir, FILE_NAME)

    /** Saved URIs in queue order, or null when nothing is saved. */
    fun read(context: Context): List<String>? = synchronized(lock) {
        val app = context.applicationContext
        val file = file(app)
        if (file.isFile) {
            return runCatching { file.readLines(Charsets.UTF_8).filter(String::isNotEmpty) }
                .getOrNull()?.takeIf { it.isNotEmpty() }
        }
        val prefs = app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val legacy = prefs.getString(LEGACY_KEY, null) ?: return null
        val uris = legacy.split('|').mapNotNull { value ->
            runCatching { String(Base64.decode(value, Base64.NO_WRAP), Charsets.UTF_8) }.getOrNull()
        }.filter(String::isNotEmpty)
        if (uris.isNotEmpty()) writeLocked(app, uris)
        prefs.edit().remove(LEGACY_KEY).apply()
        uris.takeIf { it.isNotEmpty() }
    }

    fun write(context: Context, uris: List<String>) = synchronized(lock) {
        val app = context.applicationContext
        if (uris.isEmpty()) clearLocked(app) else writeLocked(app, uris)
    }

    fun clear(context: Context) = synchronized(lock) { clearLocked(context.applicationContext) }

    private fun writeLocked(app: Context, uris: List<String>) {
        val target = file(app)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "$FILE_NAME.tmp")
        runCatching {
            temp.bufferedWriter(Charsets.UTF_8).use { out ->
                // A URI with a line break would split into two entries; such an item cannot be restored.
                uris.forEach { uri -> if ('\n' !in uri && '\r' !in uri) { out.write(uri); out.write("\n") } }
            }
            if (!temp.renameTo(target)) { target.delete(); temp.renameTo(target) }
        }.onFailure { temp.delete() }
        app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).edit().remove(LEGACY_KEY).apply()
    }

    private fun clearLocked(app: Context) {
        file(app).delete()
        app.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE).edit().remove(LEGACY_KEY).apply()
    }
}
