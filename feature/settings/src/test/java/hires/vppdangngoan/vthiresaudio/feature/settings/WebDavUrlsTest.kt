package hires.vppdangngoan.vthiresaudio.feature.settings

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class WebDavUrlsTest {
    private val base = "https://nas/Music/".toHttpUrl()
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
