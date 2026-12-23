package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.database.MusicDatabase
import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity

/** Parent id of a search result list: this prefix and the query. */
internal const val SEARCH_PARENT = "search:"

/** Largest queue made from a browsed list, and how much of it may come before the tapped song. */
internal const val BROWSED_QUEUE_LIMIT = 1_000
private const val BROWSED_BEFORE = 200

/**
 * Car hosts send only the tapped song, so playing song 5 of an album stopped after it. This remembers
 * the song lists each client was given; the newest one holding the tapped song becomes the queue.
 * Newest list alone is not enough: hosts load other tabs ahead of time. Lists outlive a disconnect,
 * because a car browses and controls over two connections that close separately.
 */
internal class BrowsedLists(private val maxListsPerClient: Int = 24) {
    data class Place(val parentId: String, val index: Int)

    private val clients = HashMap<String, LinkedHashMap<String, HashMap<String, Int>>>()

    @Synchronized fun remember(client: String, parentId: String, offset: Int, mediaIds: List<String>) {
        if (mediaIds.isEmpty()) return
        val lists = clients.getOrPut(client) { LinkedHashMap() }
        // Page 0 starts the list afresh; later pages add to it. Either way it becomes the newest list.
        val previous = lists.remove(parentId)
        val positions = if (offset == 0 || previous == null) HashMap() else previous
        mediaIds.forEachIndexed { index, id -> positions[id] = offset + index }
        lists[parentId] = positions
        while (lists.size > maxListsPerClient) lists.remove(lists.keys.first())
    }

    @Synchronized fun locate(client: String, mediaId: String): Place? =
        clients[client]?.entries?.lastOrNull { mediaId in it.value }?.let { Place(it.key, it.value.getValue(mediaId)) }
}

/** One page of the songs a browse parent holds; unknown parents list all songs, as before. */
internal suspend fun browsedTracks(database: MusicDatabase, parentId: String, limit: Int, offset: Int): List<TrackEntity> {
    val library = database.libraryDao()
    fun id(prefix: String) = parentId.removePrefix(prefix).toLongOrNull()
    return when {
        parentId == "favorites" -> library.getFavoriteTracksPage(limit, offset)
        parentId == "history" -> library.getRecentlyPlayedPage(limit, offset)
        parentId.startsWith(SEARCH_PARENT) -> library.searchLibraryPage(parentId.removePrefix(SEARCH_PARENT), limit, offset)
        parentId.startsWith("quality:") -> database.trackDao().getQualityPage(parentId.removePrefix("quality:"), limit, offset)
        parentId.startsWith("playlist:") -> id("playlist:")?.let { database.playlistDao().getTracksPage(it, limit, offset) }.orEmpty()
        parentId.startsWith("album:") -> id("album:")?.let { database.trackDao().getAlbumTracksPage(it, limit, offset) }.orEmpty()
        parentId.startsWith("artist:") -> id("artist:")?.let { database.trackDao().findArtistById(it) }
            ?.let { database.trackDao().getArtistTracksPage(it.id, it.name, limit, offset) }.orEmpty()
        else -> library.getSongsPage(limit, offset)
    }
}

/** The list around the tapped song and the song's index in it, or null when the song is no longer there. */
internal suspend fun browsedQueue(database: MusicDatabase, place: BrowsedLists.Place, mediaId: String): Pair<List<TrackEntity>, Int>? {
    val tracks = browsedTracks(database, place.parentId, BROWSED_QUEUE_LIMIT, (place.index - BROWSED_BEFORE).coerceAtLeast(0))
    val index = tracks.indexOfFirst { it.uri == mediaId }
    return if (index < 0) null else tracks to index
}
