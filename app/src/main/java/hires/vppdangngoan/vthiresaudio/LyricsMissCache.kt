package hires.vppdangngoan.vthiresaudio

import android.content.Context
import java.io.File

/**
 * Songs the online providers had no lyrics for, so a later bulk download does not ask again for
 * [TTL_MS]. LRCLIB lets one address make about one request per second, so asking again for thousands
 * of songs it never had costs hours. An entry is keyed by the track URI and the title, artist and
 * length it was asked with; editing any of them asks again.
 */
internal class LyricsMissCache(context: Context, private val now: () -> Long = System::currentTimeMillis) {
    private val file = File(context.filesDir, "lyrics_misses.tsv")
    private val entries = HashMap<String, Pair<String, Long>>()

    init {
        runCatching {
            if (file.exists()) file.forEachLine { line ->
                val parts = line.split('\t')
                val checkedAt = parts.getOrNull(2)?.toLongOrNull() ?: return@forEachLine
                if (now() - checkedAt < TTL_MS) entries[parts[0]] = parts[1] to checkedAt
            }
        }
    }

    @Synchronized fun recentlyMissed(uri: String, query: String): Boolean = entries[uri]?.first == key(query)

    private var unsaved = 0

    /** Saved every few dozen entries too: a killed process never reaches the final [save]. */
    @Synchronized fun remember(uri: String, query: String) {
        entries[uri] = key(query) to now()
        if (++unsaved >= SAVE_EVERY) save()
    }

    @Synchronized fun forget(uri: String) { entries.remove(uri) }

    /** Rewrites the file with the live entries only, so expired ones do not pile up. */
    @Synchronized fun save() {
        unsaved = 0
        runCatching {
            val temporary = File(file.parentFile, file.name + ".tmp")
            temporary.bufferedWriter().use { out ->
                for ((uri, value) in entries) if ('\t' !in uri && '\n' !in uri) out.append(uri).append('\t').append(value.first).append('\t').append(value.second.toString()).append('\n')
            }
            if (!temporary.renameTo(file)) { file.delete(); temporary.renameTo(file) }
        }
    }

    private fun key(query: String) = Integer.toHexString(query.hashCode())

    companion object {
        const val TTL_MS = 30L * 24 * 60 * 60 * 1000
        private const val SAVE_EVERY = 50
        fun query(title: String, artist: String?, durationSeconds: Int?, providers: List<String>) =
            "$title\u0001${artist.orEmpty()}\u0001${durationSeconds ?: 0}\u0001${providers.joinToString(",")}"
    }
}
