package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText
import org.json.JSONObject

/** Keep the source text for recovery, even when a user override wins. */
internal fun TrackEntity.normalizedMetadata(previous: TrackEntity?): TrackEntity {
    val original = originalMetadata ?: JSONObject().put("title", title).put("albumArtist", albumArtist)
        .put("genre", genre).put("year", year).put("trackNumber", trackNumber).put("discNumber", discNumber)
        .put("artistName", artistName).put("artistId", artistId).put("albumId", albumId).toString()
    val normalized = copy(id = previous?.id ?: id, title = MetadataText.clean(title), albumArtist = albumArtist?.let(MetadataText::clean),
        artistName = artistName?.let(MetadataText::clean), genre = genre?.let(MetadataText::clean), originalMetadata = original)
    return if (previous?.metadataEdited == true) normalized.copy(
        title = previous.title, albumArtist = previous.albumArtist, genre = previous.genre, year = previous.year,
        trackNumber = previous.trackNumber, discNumber = previous.discNumber,
        artistId = previous.artistId, artistName = previous.artistName, albumId = previous.albumId, metadataEdited = true,
    ) else normalized
}
