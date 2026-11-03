package hires.vppdangngoan.vthiresaudio.source.navidrome

import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class NavidromeStreamQualityTest {
    private fun parameters(url: String) = URI(url).rawQuery.split('&').associate {
        URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
    }

    @Test fun dataSaverRequestsServerSideAacAt128KbpsWithoutExposingPassword() {
        val url = navidromeStreamUrl("https://nas/music/", "user name", "private password", "song/1 +", NavidromeStreamQuality.AAC_128)
        val query = parameters(url)
        assertEquals("aac", query["format"])
        assertEquals("128", query["maxBitRate"])
        assertEquals("song/1 +", query["id"])
        assertEquals("user name", query["u"])
        assertFalse(url.contains("private"))
    }

    @Test fun originalRemainsTheDefaultForOfflineAndSmartCacheDownloads() {
        val original = parameters(navidromeStreamUrl("https://nas", "user", "password", "song"))
        assertEquals("raw", original["format"])
        assertFalse(original.containsKey("maxBitRate"))
    }
}
