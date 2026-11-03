package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.database.TrackEntity

/** Resolve saved IDs in queue order, retaining duplicates and omitting removed tracks. */
internal suspend fun loadQueueTracks(
    storedIds: List<String>,
    findTracks: suspend (List<String>) -> List<TrackEntity>,
): List<TrackEntity> {
    val tracksByUri = mutableMapOf<String, TrackEntity>()
    // Stay below SQLite bind limits on older devices. Lookup order is not queue order.
    for (batch in storedIds.distinct().chunked(500)) {
        findTracks(batch).forEach { track -> tracksByUri[track.uri] = track }
    }
    return storedIds.mapNotNull(tracksByUri::get)
}

internal data class SavedPosition(val uri: String, val index: Int, val positionMs: Long)

/** Written by the service, which keeps playing after the UI is gone. Small so it can be written often. */
internal object PlaybackPositionStore {
    private const val PREFS = "playback_position"
    fun save(context: android.content.Context, position: SavedPosition) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putString("uri", position.uri).putInt("index", position.index).putLong("position", position.positionMs).apply()
    }
    fun read(context: android.content.Context): SavedPosition? {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val uri = prefs.getString("uri", null) ?: return null
        return SavedPosition(uri, prefs.getInt("index", 0), prefs.getLong("position", 0L))
    }
}

/** Index and position within [storedIds]. Installs that predate the store fall back to the queue's own values. */
internal fun resolveSavedPosition(storedIds: List<String>, saved: SavedPosition?, legacyIndex: Int, legacyPositionMs: Long): Pair<Int, Long> {
    if (saved == null) return legacyIndex to legacyPositionMs
    if (storedIds.getOrNull(saved.index) == saved.uri) return saved.index to saved.positionMs
    val moved = storedIds.indexOf(saved.uri)
    // The saved song is no longer queued, so its position says nothing about this queue.
    return if (moved >= 0) moved to saved.positionMs else legacyIndex to 0L
}

/** Maps the saved index onto the restored queue, which may have lost tracks before it. */
internal fun restoredQueueIndex(storedIds: List<String>, storedIndex: Int, restoredUris: Set<String>, restoredCount: Int): Int =
    storedIds.take(storedIndex.coerceIn(0, storedIds.lastIndex) + 1).count { it in restoredUris }
        .minus(1).coerceIn(0, restoredCount - 1)
