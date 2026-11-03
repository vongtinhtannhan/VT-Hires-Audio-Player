package hires.vppdangngoan.vthiresaudio.core.database

/** Missing optional metadata from a scan is not a request to delete user data. */
fun TrackEntity.preservingUserData(previous: TrackEntity?): TrackEntity = copy(
    id = previous?.id ?: id,
    dateAdded = previous?.dateAdded ?: dateAdded,
    lastPlayedAt = previous?.lastPlayedAt,
    playCount = previous?.playCount ?: 0,
    isFavorite = previous?.isFavorite ?: false,
    favoriteAt = previous?.favoriteAt,
    lyricsId = lyricsId ?: previous?.lyricsId,
    artworkId = artworkId ?: previous?.artworkId,
)
