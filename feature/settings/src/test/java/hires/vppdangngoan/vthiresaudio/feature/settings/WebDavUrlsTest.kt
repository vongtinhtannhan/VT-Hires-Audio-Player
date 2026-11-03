package hires.vppdangngoan.vthiresaudio.feature.settings

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class WebDavUrlsTest {
    private val base = "https://nas/Music/".toHttpUrl()
    @Test fun onlyAnExplicitHttpSchemeIsCleartext() {
        assertTrue(isCleartextServer("http://192.168.1.2:4533"))
        assertTrue(isCleartextServer("  HTTP://nas"))
        assertFalse(isCleartextServer("https://nas"))
        // A bare host is normalized to https://.
        assertFalse(isCleartextServer("nas.local"))
    }
    @Test fun preservesCasePlusAndResolvesRelativeToCurrentDirectory() {
        val upper = webDavResource(base, base, "Live/")
        val lower = webDavResource(base, base, "live/")
        assertNotEquals(upper.toString(), lower.toString())
        assertEquals("/Music/Live/a+b.flac", webDavResource(base, upper, "a+b.flac").encodedPath)
    }
    @Test fun rejectsCrossOriginDowngradeAndFolderEscape() {
        listOf("https://evil/Music/a", "http://nas/Music/a", "https://nas:8443/Music/a", "../secret", "https://user:pass@nas/Music/a").forEach { href ->
            try { webDavResource(base, base, href); fail("Unsafe href accepted: $href") }
            catch (_: IllegalArgumentException) { }
        }
    }
}
