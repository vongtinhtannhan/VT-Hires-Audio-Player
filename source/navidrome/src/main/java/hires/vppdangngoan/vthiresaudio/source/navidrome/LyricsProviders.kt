package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.content.Context
import android.net.Uri
import hires.vppdangngoan.vthiresaudio.core.common.EmbeddedLyricsReader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What to look up; [uri] is the track's library URI (null for a typed manual search). */
data class LyricsRequest(val uri: String?, val title: String, val artist: String?, val durationSeconds: Int? = null)

/** A found lyric and the provider that supplied it. */
data class LyricsLookup(val result: OnlineLyricsResult, val providerId: String)

interface LyricsProvider {
    val id: String
    suspend fun find(request: LyricsRequest): OnlineLyricsResult?
}

/**
 * Asks providers in order. The first one that returns time-synced lyrics wins; otherwise the first plain
 * lyric found is kept, so a plain embedded lyric is still used when no later provider has a synced one.
 * One provider failing never stops the others.
 */
class LyricsChain(private val providers: List<LyricsProvider>) {
    suspend fun find(request: LyricsRequest): LyricsLookup? = findChecked(request).lookup

    /** Also tells whether every provider answered; when one failed, "nothing found" is not final. */
    suspend fun findChecked(request: LyricsRequest): LyricsChainResult {
        var fallback: LyricsLookup? = null
        var complete = true
        for (provider in providers) {
            val result = try { provider.find(request) } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { complete = false; null } ?: continue
            if (!result.syncedLyrics.isNullOrBlank()) return LyricsChainResult(LyricsLookup(result, provider.id), complete)
            if (fallback == null && !result.plainLyrics.isNullOrBlank()) fallback = LyricsLookup(result, provider.id)
        }
        return LyricsChainResult(fallback, complete)
    }
}

data class LyricsChainResult(val lookup: LyricsLookup?, val complete: Boolean)

/** Lyrics tagged inside the file itself; works offline, local files only. */
class EmbeddedLyricsProvider(private val context: Context) : LyricsProvider {
    override val id = LyricsProviders.EMBEDDED

    override suspend fun find(request: LyricsRequest): OnlineLyricsResult? {
        val uri = request.uri?.takeIf { it.startsWith("content://") || it.startsWith("file://") } ?: return null
        val text = withContext(Dispatchers.IO) { EmbeddedLyricsReader.read(context, Uri.parse(uri)) } ?: return null
        return if (EmbeddedLyricsReader.isSynced(text)) OnlineLyricsResult(syncedLyrics = text) else OnlineLyricsResult(plainLyrics = text)
    }
}

/** LRCLIB: exact match first, then a search; line-synced LRC when available. */
class LrclibLyricsProvider(private val client: OnlineLyricsClient = OnlineLyricsClient()) : LyricsProvider {
    override val id = LyricsProviders.LRCLIB
    override suspend fun find(request: LyricsRequest): OnlineLyricsResult? =
        client.search(request.artist, request.title, request.durationSeconds)
}

/** The user's provider order and on/off switches, stored in `lyrics_preferences`. */
object LyricsProviders {
    const val EMBEDDED = "embedded"
    const val LRCLIB = "lrclib"
    val DEFAULT_ORDER = listOf(EMBEDDED, LRCLIB)
    const val PREFS = "lyrics_preferences"
    const val KEY_ORDER = "lyrics_provider_order"
    const val KEY_DISABLED = "lyrics_provider_disabled"

    /** Known ids only, without duplicates; providers missing from [stored] follow in default order. */
    fun parseOrder(stored: String?): List<String> {
        val chosen = stored.orEmpty().split(',').map { it.trim() }.filter { it in DEFAULT_ORDER }.distinct()
        return chosen + DEFAULT_ORDER.filter { it !in chosen }
    }

    fun parseDisabled(stored: String?): Set<String> = stored.orEmpty().split(',').map { it.trim() }.filter { it in DEFAULT_ORDER }.toSet()

    /** Provider ids in order, each with whether it is enabled. */
    fun settings(context: Context): List<Pair<String, Boolean>> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val disabled = parseDisabled(prefs.getString(KEY_DISABLED, null))
        return parseOrder(prefs.getString(KEY_ORDER, null)).map { it to (it !in disabled) }
    }

    fun save(context: Context, settings: List<Pair<String, Boolean>>) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_ORDER, settings.joinToString(",") { it.first })
            .putString(KEY_DISABLED, settings.filter { !it.second }.joinToString(",") { it.first })
            .apply()
    }

    fun chain(context: Context): LyricsChain {
        val app = context.applicationContext
        return LyricsChain(settings(app).filter { it.second }.map { (id, _) ->
            if (id == EMBEDDED) EmbeddedLyricsProvider(app) else LrclibLyricsProvider()
        })
    }
}
