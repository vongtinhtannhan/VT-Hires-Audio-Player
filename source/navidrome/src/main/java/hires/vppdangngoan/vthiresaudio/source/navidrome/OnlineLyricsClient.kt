package hires.vppdangngoan.vthiresaudio.source.navidrome

import com.google.gson.Gson
import okhttp3.HttpUrl
import kotlinx.coroutines.CancellationException

data class OnlineLyricsResult(val plainLyrics: String? = null, val syncedLyrics: String? = null)

internal data class LyricsSearchResult(val plainLyrics: String? = null, val syncedLyrics: String? = null, val duration: Double? = null)

class OnlineLyricsClient {
    suspend fun search(artist: String?, title: String, durationSeconds: Int? = null): OnlineLyricsResult? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val lyricTitle = normalizeTitle(title)
            val url = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegment("api").addPathSegment("get")
                .addQueryParameter("artist_name", artist.orEmpty()).addQueryParameter("track_name", lyricTitle)
                .apply { durationSeconds?.takeIf { it > 0 }?.let { addQueryParameter("duration", it.toString()) } }.build()
            // /api/get needs an artist (LRCLIB answers 400 without one), so skip it then.
            val exact = if (artist.isNullOrBlank()) null else LrclibGate.get(url)?.let { Gson().fromJson(it, OnlineLyricsResult::class.java) }
            exact ?: run {
                // /api/get is exact-match only. Fall back to LRCLIB search so
                // compilation tags, punctuation and remix names still work.
                val searchUrl = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegment("api").addPathSegment("search")
                    .addQueryParameter("track_name", lyricTitle).addQueryParameter("artist_name", artist?.trim().orEmpty()).build()
                val body = LrclibGate.get(searchUrl) ?: return@run null
                val matches = Gson().fromJson(body, Array<LyricsSearchResult>::class.java).orEmpty()
                    .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
                bestMatch(matches, durationSeconds, requireLength = artist.isNullOrBlank())?.let { OnlineLyricsResult(it.plainLyrics, it.syncedLyrics) }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: java.io.IOException) {
            // "Could not ask" is not "no lyrics": the caller decides (LyricsChain treats it as no
            // result, a bulk download asks again later).
            throw error
        } catch (_: Throwable) {
            // Lyrics are optional. Offline/DNS/TLS failures on automotive head
            // units should produce an empty result, never terminate Now Playing.
            null
        }
    }

    /**
     * A result of about the same length first (within 3 s; synced preferred), then the first result.
     * Search lists every recording of a title, so the first one is often another version. With
     * [requireLength] (no artist to search by, so any song of that title matches) only a result of
     * the same length is taken.
     */
    internal fun bestMatch(matches: List<LyricsSearchResult>, durationSeconds: Int?, requireLength: Boolean = false): LyricsSearchResult? {
        val closeInLength = durationSeconds?.takeIf { it > 0 }?.let { wanted ->
            matches.filter { it.duration != null && kotlin.math.abs(it.duration - wanted) <= 3.0 }
        }.orEmpty()
        return closeInLength.firstOrNull { !it.syncedLyrics.isNullOrBlank() } ?: closeInLength.firstOrNull() ?: matches.firstOrNull()?.takeUnless { requireLength }
    }

    private fun normalizeTitle(title: String): String {
        val withoutRemix = title.replace(Regex("(?i)\\bremix\\b"), "")
        return withoutRemix
            .replace(Regex("\\(\\s*[,:;\\-–—]*\\s*\\)"), "")
            .replace(Regex("\\[\\s*[,:;\\-–—]*\\s*\\]"), "")
            .replace(Regex("\\s{2,}"), " ")
            .trim(' ', '-', '–', '—', '(', ')', '[', ']')
            .ifBlank { title.trim() }
    }
}
