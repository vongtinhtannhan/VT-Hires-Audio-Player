package hires.vppdangngoan.vthiresaudio.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import hires.vppdangngoan.vthiresaudio.core.model.MetadataText

/** Merge Unicode aliases without replacing tracks or their user-owned relationships. */
internal fun normalizeMetadataIdentities(db: SupportSQLiteDatabase) {
    val artists = mutableListOf<Pair<Long, String>>()
    db.query("SELECT id, name FROM artists ORDER BY id").use { c ->
        while (c.moveToNext()) artists += c.getLong(0) to MetadataText.clean(c.getString(1))
    }
    val canonicalArtists = artists.groupBy { it.second }.mapValues { it.value.first().first }
    val artistIds = artists.associate { it.first to canonicalArtists.getValue(it.second) }
    data class Album(val id: Long, val title: String, val owner: Long?)
    val albums = mutableListOf<Album>()
    db.query("SELECT id, title, artistId FROM albums ORDER BY id").use { c ->
        while (c.moveToNext()) {
            val owner = if (c.isNull(2)) null else c.getLong(2)
            albums += Album(c.getLong(0), MetadataText.clean(c.getString(1)), owner?.let { artistIds[it] ?: it })
        }
    }
    val canonicalAlbums = albums.groupBy { it.title to it.owner }.mapValues { it.value.first().id }
    for (album in albums) {
        val canonical = canonicalAlbums.getValue(album.title to album.owner)
        if (canonical != album.id) {
            db.execSQL("UPDATE tracks SET albumId = ? WHERE albumId = ?", arrayOf<Any?>(canonical, album.id))
            db.execSQL("DELETE FROM albums WHERE id = ?", arrayOf<Any?>(album.id))
        }
    }
    for (album in albums) if (canonicalAlbums.getValue(album.title to album.owner) == album.id)
        db.execSQL("UPDATE albums SET title = ?, artistId = ? WHERE id = ?", arrayOf<Any?>(album.title, album.owner, album.id))
    for ((id, _) in artists) {
        val canonical = artistIds.getValue(id)
        if (id != canonical) {
            db.execSQL("UPDATE tracks SET artistId = ? WHERE artistId = ?", arrayOf<Any?>(canonical, id))
            db.execSQL("DELETE FROM artists WHERE id = ?", arrayOf<Any?>(id))
        }
    }
    for ((id, name) in artists) if (artistIds.getValue(id) == id)
        db.execSQL("UPDATE artists SET name = ? WHERE id = ?", arrayOf<Any?>(name, id))
}
