package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningRuleTest {
    @Test fun recordsAfterThirtySecondsForLongTrack() {
        val rule = ListeningRule()
        assertFalse(rule.shouldRecord("song", 29_999, 180_000))
        assertTrue(rule.shouldRecord("song", 30_000, 180_000))
        assertFalse(rule.shouldRecord("song", 60_000, 180_000))
    }

    @Test fun recordsAgainAfterTrackTransitionReset() {
        val rule = ListeningRule()
        assertTrue(rule.shouldRecord("song", 30_000, 180_000))
        rule.reset("song")
        assertTrue(rule.shouldRecord("song", 30_000, 180_000))
    }
}
