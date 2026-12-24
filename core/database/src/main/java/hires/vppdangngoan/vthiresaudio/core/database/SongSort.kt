package hires.vppdangngoan.vthiresaudio.core.database

/** Order of the library's song list; [key] is what is stored and sent to the playback service. */
enum class SongSort(val key: String) {
    TITLE("title"), ADDED("added"), PLAYED("played"), ARTIST("artist"), DURATION("duration"), QUALITY("quality");

    companion object {
        fun from(key: String?): SongSort = entries.firstOrNull { it.key == key } ?: TITLE
    }
}

// Title, added and played are served by indexes; the others sort the filtered songs.
internal const val SONG_ORDER = " ORDER BY tracks.titleSort, tracks.id"
internal const val ADDED_ORDER = " ORDER BY tracks.dateAdded DESC, tracks.id DESC"
internal const val PLAYED_ORDER = " ORDER BY tracks.playCount DESC, tracks.lastPlayedAt DESC, tracks.titleSort, tracks.id"
private const val ARTIST_KEY = "(SELECT NULLIF(artists.nameSort, '') FROM artists WHERE artists.id = tracks.artistId)"
internal const val ARTIST_ORDER = " ORDER BY $ARTIST_KEY IS NULL, $ARTIST_KEY, tracks.titleSort, tracks.id"
internal const val DURATION_ORDER = " ORDER BY tracks.durationMs IS NULL, tracks.durationMs DESC, tracks.titleSort, tracks.id"
internal const val QUALITY_ORDER = " ORDER BY CASE LOWER(tracks.qualityCategory) WHEN 'hires' THEN 0 WHEN 'lossless' THEN 1 WHEN 'lossy' THEN 2 ELSE 3 END, tracks.sampleRate DESC, tracks.bitDepth DESC, tracks.titleSort, tracks.id"
