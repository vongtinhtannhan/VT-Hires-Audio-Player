package hires.vppdangngoan.vthiresaudio.core.database

import java.net.URLDecoder
import java.util.Locale

/** One playlist line: where the file is and what `#EXTINF` says about it. */
data class M3uEntry(val location: String, val title: String? = null, val artist: String? = null, val durationSec: Int? = null)

data class M3uPlaylist(val name: String?, val entries: List<M3uEntry>)

/** The columns playlist import needs to find a library track. */
data class LibraryTrackRef(val id: Long, val uri: String, val title: String, val artistName: String?, val albumArtist: String?)

data class M3uMatch(val trackIds: List<Long>, val unmatched: List<M3uEntry>)

/**
 * Extended M3U / M3U8 reader and writer.
 *
 * Export writes a readable path where the source has one (`Music/Album/song.flac` for a storage
 * folder, the share path for SMB/WebDAV) so other players can resolve it, and the raw URI when it
 * has none (MediaStore ids, Navidrome). Import matches by exact URI first, then by file name and
 * trailing path, then by `Artist - Title`; anything ambiguous is reported, not guessed.
 */
object M3u8 {
    private const val MAX_ENTRIES = 100_000

    fun write(tracks: List<TrackEntity>, name: String? = null): String = buildString {
        append("#EXTM3U\n")
        name?.let { clean(it)?.let { playlist -> append("#PLAYLIST:").append(playlist).append('\n') } }
        for (track in tracks) {
            val seconds = track.durationMs?.takeIf { it > 0 }?.let { (it + 500) / 1000 } ?: -1
            val artist = clean(track.artistName ?: track.albumArtist)
            val label = if (artist != null) "$artist - ${clean(track.title) ?: ""}" else clean(track.title).orEmpty()
            append("#EXTINF:").append(seconds).append(',').append(label).append('\n')
            append(exportLocation(track.uri)).append('\n')
        }
    }

    private fun clean(text: String?): String? = text?.replace('\r', ' ')?.replace('\n', ' ')?.trim()?.takeIf { it.isNotEmpty() }

    fun parse(text: String): M3uPlaylist {
        var name: String? = null
        var pending: M3uEntry? = null
        val entries = ArrayList<M3uEntry>()
        for (raw in text.dropWhile { it.code == 0xFEFF }.lineSequence()) {
            val line = raw.trim()
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTINF:", ignoreCase = true) -> pending = parseInfo(line.substring(8))
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> name = line.substring(10).trim().takeIf { it.isNotEmpty() }
                line.startsWith("#") -> Unit
                else -> {
                    if (entries.size < MAX_ENTRIES) entries += (pending ?: M3uEntry(line)).copy(location = decodeFileUri(line))
                    pending = null
                }
            }
        }
        return M3uPlaylist(name, entries)
    }

    /** `123 tvg-id="x",Artist - Title` -> duration 123, artist/title split at the first " - ". */
    private fun parseInfo(info: String): M3uEntry {
        val comma = info.indexOf(',')
        val head = if (comma >= 0) info.substring(0, comma) else info
        val label = if (comma >= 0) info.substring(comma + 1).trim() else ""
        val duration = Regex("^\\s*(-?\\d+)").find(head)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        val split = label.indexOf(" - ")
        return if (split > 0) M3uEntry("", label.substring(split + 3).trim().ifEmpty { null }, label.substring(0, split).trim().ifEmpty { null }, duration)
        else M3uEntry("", label.ifEmpty { null }, null, duration)
    }

    private fun decodeFileUri(line: String): String =
        if (line.startsWith("file://", ignoreCase = true)) percentDecode(line.substring(7)) else line

    private fun percentDecode(text: String): String =
        runCatching { URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)

    /** A path other players can read, or the URI itself when the source has no file path. */
    fun exportLocation(uri: String): String = when {
        uri.startsWith("content://") -> {
            val document = if ("/document/" in uri) uri.substringAfterLast("/document/") else uri.substringAfterLast('/')
            val decoded = percentDecode(document)
            val path = if (':' in decoded && '/' !in decoded.substringBefore(':')) decoded.substringAfter(':') else decoded
            // A MediaStore id such as "123" is not a path; keep the URI so this app can still match it.
            if ('.' in path.substringAfterLast('/') && path.isNotBlank()) path else uri
        }
        uri.startsWith("smb://") || uri.startsWith("webdav://") -> uri.substringAfter("://").substringAfter('/', uri)
        uri.startsWith("file://") -> percentDecode(uri.substring(7))
        else -> uri
    }

    private fun normalizePath(path: String): String =
        percentDecode(path).replace('\\', '/').lowercase(Locale.ROOT).trim().trimStart('.', '/').trimEnd('/')

    private fun segments(path: String): List<String> = normalizePath(path).split('/').filter { it.isNotEmpty() }

    /** Number of trailing path segments two paths share. */
    private fun commonSuffix(a: List<String>, b: List<String>): Int {
        var count = 0
        while (count < a.size && count < b.size && a[a.size - 1 - count] == b[b.size - 1 - count]) count++
        return count
    }

    fun match(entries: List<M3uEntry>, library: List<LibraryTrackRef>): M3uMatch {
        val byUri = HashMap<String, LibraryTrackRef>(library.size * 2)
        library.forEach { byUri.putIfAbsent(it.uri, it) }
        val byFile = HashMap<String, MutableList<Pair<LibraryTrackRef, List<String>>>>()
        library.forEach { track ->
            val parts = segments(exportLocation(track.uri))
            parts.lastOrNull()?.let { byFile.getOrPut(it) { mutableListOf() } += track to parts }
        }
        val byTitle = HashMap<Pair<String, String>, MutableList<LibraryTrackRef>>()
        val byTitleOnly = HashMap<String, MutableList<LibraryTrackRef>>()
        library.forEach { track ->
            val title = DuplicateFinder.normalize(track.title)
            if (title.isEmpty()) return@forEach
            byTitleOnly.getOrPut(title) { mutableListOf() } += track
            val artist = DuplicateFinder.normalize(track.artistName ?: track.albumArtist)
            if (artist.isNotEmpty()) byTitle.getOrPut(title to artist) { mutableListOf() } += track
        }

        val ids = LinkedHashSet<Long>()
        val unmatched = ArrayList<M3uEntry>()
        for (entry in entries) {
            val found = byUri[entry.location]
                ?: matchByPath(entry.location, byFile)
                ?: matchByTitle(entry, byTitle, byTitleOnly)
            if (found != null) ids += found.id else unmatched += entry
        }
        return M3uMatch(ids.toList(), unmatched)
    }

    private fun matchByPath(location: String, byFile: Map<String, List<Pair<LibraryTrackRef, List<String>>>>): LibraryTrackRef? {
        val parts = segments(location)
        val candidates = byFile[parts.lastOrNull() ?: return null] ?: return null
        if (candidates.size == 1) return candidates.single().first
        // Several files share the name: only a strictly longer shared folder path decides.
        val scored = candidates.map { it.first to commonSuffix(parts, it.second) }.sortedByDescending { it.second }
        return scored.first().takeIf { scored.size == 1 || it.second > scored[1].second }?.first
    }

    private fun matchByTitle(
        entry: M3uEntry,
        byTitle: Map<Pair<String, String>, List<LibraryTrackRef>>,
        byTitleOnly: Map<String, List<LibraryTrackRef>>,
    ): LibraryTrackRef? {
        val title = DuplicateFinder.normalize(entry.title).ifEmpty { return null }
        val artist = DuplicateFinder.normalize(entry.artist)
        val pool = if (artist.isNotEmpty()) byTitle[title to artist] else byTitleOnly[title]
        return pool?.singleOrNull()
    }
}
