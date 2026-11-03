package hires.vppdangngoan.vthiresaudio.source.navidrome

import org.junit.Assert.*
import org.junit.Test

class NavidromeIdentityTest {
    @Test fun oldBackupFromAnotherAccountCannotUseTheCurrentAccountsAlias() {
        val alice = NavidromeIdentity.uri("https://nas", "Alice", "42")
        assertEquals(alice, NavidromeIdentity.legacyBackupUri("https://nas", "Alice", "navidrome://42", alice))
        try { NavidromeIdentity.legacyBackupUri("https://nas", "Bob", "navidrome://42", alice); fail("Wrong backup owner accepted") }
        catch (_: IllegalArgumentException) { }
        try { NavidromeIdentity.legacyBackupUri("https://nas", "Alice", "navidrome://42", null); fail("Ambiguous legacy ID accepted") }
        catch (_: IllegalArgumentException) { }
    }
    @Test fun separatesServersAccountsAndCaseSensitivePaths() {
        val first = NavidromeIdentity.uri("https://nas/Music", "Alice", "42")
        assertNotEquals(first, NavidromeIdentity.uri("https://other/Music", "Alice", "42"))
        assertNotEquals(first, NavidromeIdentity.uri("https://nas/Music", "Bob", "42"))
        assertNotEquals(first, NavidromeIdentity.uri("https://nas/music", "Alice", "42"))
        assertEquals(first, NavidromeIdentity.uri("https://NAS:443/Music/", "Alice", "42"))
    }
    @Test fun roundTripsEncodedSongIdsAndRejectsDifferentAccount() {
        val payload = NavidromeIdentity.payload("https://nas", "Alice", "song + ü")
        assertEquals("song + ü", NavidromeIdentity.remoteId("https://nas", "Alice", payload))
        try { NavidromeIdentity.remoteId("https://nas", "Bob", payload); fail("Wrong owner accepted") }
        catch (_: IllegalArgumentException) { }
        assertNull(NavidromeIdentity.parse("42"))
    }
}
