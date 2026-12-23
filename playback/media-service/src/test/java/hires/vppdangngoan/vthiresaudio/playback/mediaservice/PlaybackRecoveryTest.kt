package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.playback.mediaservice.PlaybackRecovery.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryTest {
    private val recovery = PlaybackRecovery()
    private fun fail(kind: PlaybackFailure, uri: String = "navidrome://1", online: Boolean = true, hasNext: Boolean = true, playing: Boolean = true) =
        recovery.onError(uri, kind, wantsToPlay = playing, online = online, hasNext = hasNext)

    @Test fun missingSongIsSkippedWithoutRetry() {
        assertEquals(Action.Skip, fail(PlaybackFailure.NOT_FOUND))
        assertEquals(Action.Skip, fail(PlaybackFailure.UNSUPPORTED, uri = "content://1"))
    }

    @Test fun skippingStopsAfterFiveBrokenSongsInARow() {
        repeat(5) { assertEquals(Action.Skip, fail(PlaybackFailure.NOT_FOUND, "smb://1/$it")) }
        assertEquals(Action.Stop, fail(PlaybackFailure.NOT_FOUND, "smb://1/6"))
    }

    @Test fun aSongThatPlaysClearsTheBrokenCount() {
        repeat(5) { fail(PlaybackFailure.NOT_FOUND, "smb://1/$it") }
        recovery.onStablePlayback()
        assertEquals(Action.Skip, fail(PlaybackFailure.NOT_FOUND, "smb://1/9"))
    }

    @Test fun lastSongAndPausedPlayerStop() {
        assertEquals(Action.Stop, fail(PlaybackFailure.NOT_FOUND, hasNext = false))
        assertEquals(Action.Stop, fail(PlaybackFailure.NOT_FOUND, playing = false))
        assertEquals(Action.Stop, fail(PlaybackFailure.TIMEOUT, playing = false))
    }

    @Test fun problemsThatEverySongSharesDoNotSkip() {
        assertEquals(Action.Stop, fail(PlaybackFailure.AUTH))
        assertEquals(Action.Stop, fail(PlaybackFailure.OUTPUT))
    }

    @Test fun networkFailureRetriesTwiceThenWaitsForTheNetwork() {
        assertEquals(Action.Retry(750L), fail(PlaybackFailure.TIMEOUT))
        assertEquals(Action.Retry(3_000L), fail(PlaybackFailure.NETWORK))
        assertEquals(Action.WaitForNetwork, fail(PlaybackFailure.NETWORK))
        assertEquals("another song gets its own retries", Action.Retry(750L), fail(PlaybackFailure.NETWORK, "navidrome://2"))
    }

    @Test fun offlineWaitsAtOnceButOnlyForRemoteSongs() {
        assertEquals(Action.WaitForNetwork, fail(PlaybackFailure.NETWORK, online = false))
        assertEquals(Action.WaitForNetwork, fail(PlaybackFailure.OTHER, online = false))
        assertEquals(Action.Skip, fail(PlaybackFailure.OTHER, uri = "content://1", online = false))
    }

    @Test fun serverErrorIsRetriedThenSkipped() {
        assertEquals(Action.Retry(750L), fail(PlaybackFailure.SERVER))
        assertEquals(Action.Retry(3_000L), fail(PlaybackFailure.SERVER))
        assertEquals(Action.Skip, fail(PlaybackFailure.SERVER))
    }

    @Test fun waitingEndsAfterOneUseOrTenMinutes() {
        recovery.waitForNetwork(nowMs = 1_000L)
        assertTrue(recovery.takeNetworkWait(nowMs = 60_000L))
        assertFalse("a wait resumes only once", recovery.takeNetworkWait(nowMs = 60_001L))
        recovery.waitForNetwork(nowMs = 0L)
        assertFalse(recovery.takeNetworkWait(nowMs = 10 * 60_000L + 1))
    }

    @Test fun returningNetworkGivesTheSongFreshRetries() {
        repeat(2) { fail(PlaybackFailure.NETWORK) }
        recovery.waitForNetwork(0L)
        recovery.takeNetworkWait(1L)
        assertEquals(Action.Retry(750L), fail(PlaybackFailure.NETWORK))
    }
}
