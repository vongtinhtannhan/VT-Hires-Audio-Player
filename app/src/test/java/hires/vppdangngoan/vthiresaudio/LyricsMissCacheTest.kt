package hires.vppdangngoan.vthiresaudio

import org.junit.Assert.assertNotEquals
import org.junit.Test

class LyricsMissCacheTest {
    @Test fun enablingOnlineProviderInvalidatesMissKey() {
        val offline = LyricsMissCache.query("Song", "Artist", 120, listOf("embedded"))
        val online = LyricsMissCache.query("Song", "Artist", 120, listOf("embedded", "lrclib"))
        assertNotEquals(offline.hashCode(), online.hashCode())
    }
}
