package hires.vppdangngoan.vthiresaudio.source.navidrome

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavidromeAuthTest {
    @Test fun credentialsUseSaltedToken() {
        val first = subsonicCredentials("secret")
        val second = subsonicCredentials("secret")
        assertNotEquals(first.salt, second.salt)
        assertNotEquals(first.token, second.token)
        assertTrue(first.token.matches(Regex("[0-9a-f]{32}")))
    }

    @Test fun streamUrlDoesNotContainPassword() {
        val url = navidromeStreamUrl("https://music.example/", "user name", "secret password", "track/1")
        assertTrue(url.startsWith("https://music.example/rest/stream.view?"))
        assertTrue(url.contains("user+name"))
        assertTrue(url.contains("track%2F1"))
        assertFalse(url.contains("secret password"))
        assertTrue("Streaming and offline downloads must request the original file", url.contains("&format=raw"))
    }

    @Test fun coverUrlUsesCoverArtEndpoint() {
        val url = navidromeCoverUrl("https://music.example", "user", "secret", "album-art")
        assertTrue(url.contains("/rest/getCoverArt.view?"))
        assertFalse(url.contains("secret"))
    }
}
