package hires.vppdangngoan.vthiresaudio.feature.settings

import androidx.room.Room
import hires.vppdangngoan.vthiresaudio.core.database.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class LibraryFoldersAndSortTest {
    private fun inDatabase(block: suspend (MusicDatabase) -> Unit) = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), MusicDatabase::class.java).build()
        try { block(db) } finally { db.close() }
    }

    @Test fun searchFindsSongsByAlbumNameWithoutDiacritics() = inDatabase { db ->
        val album = db.libraryDao().upsertAlbum(AlbumEntity(title = "Tình khúc"))
        db.trackDao().upsertAll(listOf(
            TrackEntity(sourceId = 1, uri = "in", title = "Bài một", albumId = album),
            TrackEntity(sourceId = 1, uri = "out", title = "Bài hai"),
        ))
        assertEquals(listOf("in"), db.trackDao().getFilteredPlaybackPage("all", "all", "tinh khuc", 50, 0).map { it.uri })
        assertEquals(1, db.trackDao().observeFilteredSongCount("all", "all", "tinh khuc").first())
        assertEquals(listOf("in"), db.libraryDao().searchLibraryPage("tinh khuc", 50, 0).map { it.uri })
        assertEquals(listOf("in"), db.libraryDao().searchLibrary("Tình khúc").first().map { it.uri })
    }

    @Test fun albumsArtistsAndPlaylistsSortVietnameseNamesByTheirBaseLetter() = inDatabase { db ->
        val names = listOf("Zoo", "Đêm", "anh", "Ánh trăng", "Ba")
        val expected = listOf("anh", "Ánh trăng", "Ba", "Đêm", "Zoo")
        names.forEachIndexed { index, name ->
            val artist = db.libraryDao().upsertArtist(ArtistEntity(name = name))
            val album = db.libraryDao().upsertAlbum(AlbumEntity(title = name, artistId = artist))
            db.trackDao().upsert(TrackEntity(sourceId = 1, uri = "u$index", title = "x", albumId = album, artistId = artist, artistName = name))
            db.playlistDao().insert(PlaylistEntity(name = name))
        }
        assertEquals(expected, db.libraryDao().observeAlbums().first().map { it.title })
        assertEquals(expected, db.trackDao().getAlbumsPage(10, 0).map { it.title })
        assertEquals(expected, db.libraryDao().observeArtists().first().map { it.name })
        assertEquals(expected, db.trackDao().getArtistsPage(10, 0).map { it.name })
        assertEquals(expected, db.playlistDao().observeAll().first().map { it.name })
        assertEquals(expected, db.playlistDao().getPage(10, 0).map { it.name })
        val zoo = db.playlistDao().getAll().single { it.name == "Zoo" }
        db.playlistDao().rename(zoo.id, "Ăn")
        assertEquals(listOf("Ăn", "anh", "Ánh trăng", "Ba", "Đêm"), db.playlistDao().getAll().map { it.name })
    }

    @Test fun sameNamedFoldersOfDifferentAlbumsStaySeparate() = inDatabase { db ->
        db.trackDao().upsertAll(listOf(
            TrackEntity(sourceId = 1, uri = "smb://1/Album A/CD1/a.flac", title = "A", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Album B/CD1/b.flac", title = "B", folder = "CD1"),
        ))
        assertEquals(listOf(1, 1), db.trackDao().observeLibraryGroups("folder", "all", "all", "").first().map { it.count })
        // Hiding one of them keeps the other, also for songs scanned later.
        db.libraryExclusionDao().excludeFolders(listOf(db.trackDao().findByUri("smb://1/Album A/CD1/a.flac")!!))
        db.trackDao().upsertAll(listOf(
            TrackEntity(sourceId = 1, uri = "smb://1/Album A/CD1/a2.flac", title = "A2", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Album B/CD1/b2.flac", title = "B2", folder = "CD1"),
        ))
        assertEquals(listOf("B", "B2"), db.libraryDao().observeSongs().first().map { it.title })
    }

    @Test fun oldFolderNameRulesStillHideEveryFolderOfThatName() = inDatabase { db ->
        // As restored from a backup written before folders had a path.
        db.libraryExclusionDao().save(LibraryExclusionEntity(1, "folder", "CD1", "CD1"))
        db.trackDao().upsertAll(listOf(
            TrackEntity(sourceId = 1, uri = "smb://1/Album A/CD1/a.flac", title = "A", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Album B/CD1/b.flac", title = "B", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Album B/CD2/c.flac", title = "C", folder = "CD2"),
        ))
        assertEquals(listOf("C"), db.libraryDao().observeSongs().first().map { it.title })
        db.libraryExclusionDao().refreshVisibility()
        assertEquals(listOf("C"), db.libraryDao().observeSongs().first().map { it.title })
    }

    @Test fun folderGroupsOpenByKeyAndClashingNamesShowTheirParent() = inDatabase { db ->
        db.trackDao().upsertAll(listOf(
            TrackEntity(sourceId = 1, uri = "smb://1/Zed/CD1/a.flac", title = "A", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Album B/CD1/b.flac", title = "B", folder = "CD1"),
            TrackEntity(sourceId = 2, uri = "smb://2/Album B/CD1/c.flac", title = "C", folder = "CD1"),
            TrackEntity(sourceId = 1, uri = "smb://1/Đêm/d.flac", title = "D", folder = "Đêm"),
        ))
        val groups = db.trackDao().observeLibraryGroups("folder", "all", "all", "").first().forDisplay("folder", mapOf(1L to "NAS", 2L to "Nhà"))
        assertEquals(listOf("Album B/CD1 · NAS", "Album B/CD1 · Nhà", "Đêm", "Zed/CD1"), groups.map { it.title })
        assertEquals(listOf("C"), db.trackDao().observeByFolder(groups[1].groupKey!!).first().map { it.title })
        // A bare name, as in a link saved by an older version.
        assertEquals(listOf("A", "B", "C"), db.trackDao().observeByFolder("CD1").first().map { it.title })
    }

    @Test fun libraryGroupsSortVietnameseNamesByTheirBaseLetter() = inDatabase { db ->
        db.trackDao().upsertAll(listOf("Zoo", "Đêm", "Ánh", "Ba").mapIndexed { i, name ->
            TrackEntity(sourceId = 1, uri = "g$i", title = "x", genre = name, artistName = name, year = 2000 + i) })
        for (kind in listOf("genre", "artist"))
            assertEquals(kind, listOf("Ánh", "Ba", "Đêm", "Zoo"), db.trackDao().observeLibraryGroups(kind, "all", "all", "").first().forDisplay(kind).map { it.groupKey })
        assertEquals(listOf("2003", "2002", "2001", "2000"), db.trackDao().observeLibraryGroups("year", "all", "all", "").first().forDisplay("year").map { it.groupKey })
    }
}
