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

/** Maps the saved index onto the restored queue, which may have lost tracks before it. */
internal fun restoredQueueIndex(storedIds: List<String>, storedIndex: Int, restoredUris: Set<String>, restoredCount: Int): Int =
    storedIds.take(storedIndex.coerceIn(0, storedIds.lastIndex) + 1).count { it in restoredUris }
        .minus(1).coerceIn(0, restoredCount - 1)
