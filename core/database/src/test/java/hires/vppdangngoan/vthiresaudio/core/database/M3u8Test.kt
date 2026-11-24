package hires.vppdangngoan.vthiresaudio.core.database

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class M3u8Test {
    private fun track(id: Long, uri: String, title: String, artist: String? = "Artist", durationMs: Long? = 215_400) =
        TrackEntity(id = id, sourceId = 1, uri = uri, title = title, artistName = artist, durationMs = durationMs)

    private fun ref(id: Long, uri: String, title: String, artist: String? = "Artist") = LibraryTrackRef(id, uri, title, artist, null)

    @Test fun writesExtendedM3uWithReadablePaths() {
        val text = M3u8.write(
            listOf(
                track(1, "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FAlbum%2F01%20Song.flac", "Song"),
                track(2, "content://media/external/audio/media/123", "Other", artist = null, durationMs = null),
            ),
            name = "My list",
        )
        assertEquals(
            "#EXTM3U\n#PLAYLIST:My list\n#EXTINF:215,Artist - Song\nMusic/Album/01 Song.flac\n#EXTINF:-1,Other\ncontent://media/external/audio/media/123\n",
            text,
        )
    }

    @Test fun exportLocationForEachSource() {
        assertEquals("Music/a.flac", M3u8.exportLocation("content://x/document/primary%3AMusic%2Fa.flac"))
        assertEquals("Share/Album/a.flac", M3u8.exportLocation("smb://3/Share/Album/a.flac"))
        assertEquals("navidrome://abc", M3u8.exportLocation("navidrome://abc"))
        assertEquals("/storage/Music/a b.flac", M3u8.exportLocation("file:///storage/Music/a%20b.flac"))
    }

    @Test fun lineBreaksInTagsCannotInjectPlaylistLines() {
        val text = M3u8.write(listOf(track(1, "navidrome://x", "Evil\n#EXTINF:1,Fake", artist = "A\r\nB")))
        assertEquals(1, text.lines().count { it.startsWith("#EXTINF") })
    }

    @Test fun parsesInfoAttributesBomAndComments() {
        val playlist = M3u8.parse("﻿#EXTM3U\n#PLAYLIST:Road trip\n# a comment\n#EXTINF:215 tvg-id=\"x\",Daft Punk - One More Time\nMusic\\Daft Punk\\one.flac\n\nplain/no-info.mp3\n")
        assertEquals("Road trip", playlist.name)
        assertEquals(2, playlist.entries.size)
        assertEquals(M3uEntry("Music\\Daft Punk\\one.flac", "One More Time", "Daft Punk", 215), playlist.entries[0])
        assertEquals(M3uEntry("plain/no-info.mp3"), playlist.entries[1])
    }

    @Test fun titleWithoutArtistSeparatorKeepsWholeLabel() {
        assertEquals("Just a title", M3u8.parse("#EXTINF:10,Just a title\na.mp3").entries.single().title)
        assertNull(M3u8.parse("#EXTINF:10,Just a title\na.mp3").entries.single().artist)
    }

    @Test fun fileUrisArePercentDecoded() {
        assertEquals("/music/a b.flac", M3u8.parse("file:///music/a%20b.flac").entries.single().location)
    }

    @Test fun writeThenParseThenMatchRoundTrips() {
        val tracks = listOf(
            track(1, "content://x/document/primary%3AMusic%2FAlbum%2Fone.flac", "One"),
            track(2, "content://media/external/audio/media/9", "Two"),
        )
        val parsed = M3u8.parse(M3u8.write(tracks))
        val library = tracks.map { ref(it.id, it.uri, it.title) }
        val result = M3u8.match(parsed.entries, library)
        assertEquals(listOf(1L, 2L), result.trackIds)
        assertTrue(result.unmatched.isEmpty())
    }

    @Test fun matchesByFileNameWhenFoldersDiffer() {
        val library = listOf(ref(1, "content://x/document/primary%3AMusic%2FAlbum%2Fone.flac", "One"))
        val result = M3u8.match(listOf(M3uEntry("/sdcard/Backup/Album/ONE.flac")), library)
        assertEquals(listOf(1L), result.trackIds)
    }

    @Test fun sameFileNameInTwoFoldersIsResolvedByTrailingPath() {
        val library = listOf(
            ref(1, "content://x/document/primary%3AMusic%2FA%2F01.flac", "A1"),
            ref(2, "content://x/document/primary%3AMusic%2FB%2F01.flac", "B1"),
        )
        assertEquals(listOf(2L), M3u8.match(listOf(M3uEntry("Music/B/01.flac")), library).trackIds)
    }

    @Test fun ambiguousFileNameFallsBackToTitleAndThenIsReported() {
        val library = listOf(
            ref(1, "content://x/document/primary%3AMusic%2FA%2F01.flac", "First", "Alpha"),
            ref(2, "content://x/document/primary%3AMusic%2FB%2F01.flac", "Second", "Beta"),
        )
        assertEquals(listOf(2L), M3u8.match(listOf(M3uEntry("01.flac", "Second", "Beta")), library).trackIds)
        val none = M3u8.match(listOf(M3uEntry("01.flac")), library)
        assertTrue(none.trackIds.isEmpty())
        assertEquals(1, none.unmatched.size)
    }

    @Test fun titleMatchNeedsAUniqueTrackAndHonorsTheArtist() {
        val library = listOf(
            ref(1, "uri://1", "Song", "Alpha"),
            ref(2, "uri://2", "Song", "Beta"),
        )
        assertEquals(listOf(2L), M3u8.match(listOf(M3uEntry("gone.mp3", "song", "BETA")), library).trackIds)
        // Without an artist, "Song" is ambiguous and must not be guessed.
        assertTrue(M3u8.match(listOf(M3uEntry("gone.mp3", "Song")), library).trackIds.isEmpty())
    }

    @Test fun exactUriWinsAndDuplicateEntriesCollapseInOrder() {
        val library = listOf(ref(5, "navidrome://a", "A"), ref(6, "navidrome://b", "B"))
        val result = M3u8.match(listOf(M3uEntry("navidrome://b"), M3uEntry("navidrome://a"), M3uEntry("navidrome://b")), library)
        assertEquals(listOf(6L, 5L), result.trackIds)
    }
}
