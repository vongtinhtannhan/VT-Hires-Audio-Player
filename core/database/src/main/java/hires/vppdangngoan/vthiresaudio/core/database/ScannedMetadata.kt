package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText
import org.json.JSONObject

/** Recomputes [TrackEntity.titleSort] and [TrackEntity.searchKey] from the current fields. */
fun TrackEntity.withSortKeys(): TrackEntity = copy(
    titleSort = MetadataText.sortKey(title),
    searchKey = searchKeyOf(title, artistName, albumArtist, genre, year),
)

fun searchKeyOf(title: String?, artistName: String?, albumArtist: String?, genre: String?, year: Int?): String =
    listOf(title, artistName, albumArtist, genre, year?.toString()).map(MetadataText::sortKey).filter(String::isNotEmpty).joinToString("\u0001")

/** Keep the source text for recovery, even when a user override wins. */
internal fun TrackEntity.normalizedMetadata(previous: TrackEntity?): TrackEntity = normalizedMetadataRaw(previous).withSortKeys()

private fun TrackEntity.normalizedMetadataRaw(previous: TrackEntity?): TrackEntity {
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
