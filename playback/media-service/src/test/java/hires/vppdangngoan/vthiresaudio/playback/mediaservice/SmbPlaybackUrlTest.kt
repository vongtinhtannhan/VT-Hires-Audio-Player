package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbPlaybackUrlTest {
    @Test fun retainsConfiguredRootAndEncodesEachPathSegment() {
        assertEquals("smb://nas/Music/Albums/Artist/My%20Song.flac", smbPlaybackUrl("nas", "Music", "Albums", "Artist/My Song.flac"))
        assertEquals("smb://nas/Music/song.flac", smbPlaybackUrl("smb://nas/", "Music", "", "song.flac"))
        assertEquals("smb://nas/Music/Albums/A%2BB.flac", smbPlaybackUrl("nas", "Music", "/Albums/", "A+B.flac"))
    }
}
