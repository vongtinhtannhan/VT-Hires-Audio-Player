package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.common.WebDavTls
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class WebDavTrustStoreTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test fun aPinIsBoundToOneHostAndPort() {
        WebDavTls.trust(context, "NAS.local", 5006, "ab:cd:ef")
        assertEquals("ABCDEF", WebDavTls.pinFor(context, "nas.local", 5006))
        assertNull(WebDavTls.pinFor(context, "nas.local", 443))
        assertNull(WebDavTls.pinFor(context, "other.local", 5006))
    }

    @Test fun forgetRemovesOnlyThatPin() {
        WebDavTls.trust(context, "a.local", 443, "11")
        WebDavTls.trust(context, "b.local", 443, "22")
        WebDavTls.forget(context, "a.local", 443)
        assertNull(WebDavTls.pinFor(context, "a.local", 443))
        assertEquals("22", WebDavTls.pinFor(context, "b.local", 443))
    }

    @Test fun trustingAgainReplacesTheOldPin() {
        WebDavTls.trust(context, "c.local", 443, "AA")
        WebDavTls.trust(context, "c.local", 443, "BB")
        assertEquals("BB", WebDavTls.pinFor(context, "c.local", 443))
    }
}
