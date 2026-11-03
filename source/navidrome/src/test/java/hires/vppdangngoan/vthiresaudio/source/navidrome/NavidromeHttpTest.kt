package hires.vppdangngoan.vthiresaudio.source.navidrome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NavidromeHttpTest {
    @Test fun downloadsAreNotLimitedByTheWholeCallTimeout() {
        assertEquals(0, NavidromeHttp.downloadClient.callTimeoutMillis)
        // A stalled server must still fail.
        assertTrue(NavidromeHttp.downloadClient.readTimeoutMillis > 0)
        assertTrue(NavidromeHttp.client.callTimeoutMillis > 0)
    }
}
