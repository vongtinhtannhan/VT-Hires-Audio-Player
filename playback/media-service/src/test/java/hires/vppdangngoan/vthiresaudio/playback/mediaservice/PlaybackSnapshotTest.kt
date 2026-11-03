package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSnapshotTest {
    @Test
    fun defaultSnapshotIsStoppedAndNotShuffled() {
        val snapshot = PlaybackSnapshot()
        assertEquals(false, snapshot.isPlaying)
        assertEquals(-1, snapshot.currentIndex)
        assertEquals(Player.REPEAT_MODE_OFF, snapshot.repeatMode)
        assertEquals(false, snapshot.shuffleEnabled)
    }
}
