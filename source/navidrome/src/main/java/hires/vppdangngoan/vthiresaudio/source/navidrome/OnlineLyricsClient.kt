package hires.vppdangngoan.vthiresaudio.source.navidrome

import com.google.gson.Gson
import okhttp3.HttpUrl
import okhttp3.Request
import kotlinx.coroutines.CancellationException

data class OnlineLyricsResult(val plainLyrics: String? = null, val syncedLyrics: String? = null)

private data class LyricsSearchResult(val plainLyrics: String? = null, val syncedLyrics: String? = null)

class OnlineLyricsClient {
    suspend fun search(artist: String?, title: String, durationSeconds: Int? = null): OnlineLyricsResult? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        try {
            val lyricTitle = normalizeTitle(title)
            val url = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegment("api").addPathSegment("get")
                .addQueryParameter("artist_name", artist.orEmpty()).addQueryParameter("track_name", lyricTitle)
                .apply { durationSeconds?.takeIf { it > 0 }?.let { addQueryParameter("duration", it.toString()) } }.build()
            val request = Request.Builder().url(url).header("User-Agent", "VTHiresAudioPlayer/1.0 (Android music player)").build()
            NavidromeHttp.client.newCall(request).useCancellable { response ->
                if (response.isSuccessful) response.body?.string()?.let { Gson().fromJson(it, OnlineLyricsResult::class.java) }
                else null
            } ?: run {
                // /api/get is exact-match only. Fall back to LRCLIB search so
                // compilation tags, punctuation and remix names still work.
                val searchUrl = HttpUrl.Builder().scheme("https").host("lrclib.net").addPathSegment("api").addPathSegment("search")
                    .addQueryParameter("track_name", lyricTitle).addQueryParameter("artist_name", artist?.trim().orEmpty()).build()
                NavidromeHttp.client.newCall(Request.Builder().url(searchUrl).header("User-Agent", "VTHiresAudioPlayer/1.0 (Android music player)").build()).useCancellable { response ->
                    if (!response.isSuccessful) return@useCancellable null
                    val matches = Gson().fromJson(response.body?.string().orEmpty(), Array<LyricsSearchResult>::class.java)
                    matches.firstOrNull { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }?.let { OnlineLyricsResult(it.plainLyrics, it.syncedLyrics) }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            // Lyrics are optional. Offline/DNS/TLS failures on automotive head
            // units should produce an empty result, never terminate Now Playing.
            null
        }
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
