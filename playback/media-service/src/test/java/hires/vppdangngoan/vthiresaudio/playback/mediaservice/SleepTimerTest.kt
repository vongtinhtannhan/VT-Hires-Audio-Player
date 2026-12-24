package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SleepTimerTest {
    @Test fun stateSurvivesTheTripThroughSessionExtras() {
        val timed = SleepTimerState(endsAtMs = 90_000)
        val songs = SleepTimerState(songsLeft = 3)
        assertEquals(timed, SleepTimerState.from(timed.toBundle()))
        assertEquals(songs, SleepTimerState.from(songs.toBundle()))
        assertEquals(SleepTimerState(), SleepTimerState.from(Bundle.EMPTY))
        assertFalse(SleepTimerState().active)
        assertTrue(timed.active && songs.active)
    }

    @Test fun remainingTimeNeverGoesBelowZero() {
        assertEquals(30_000L, SleepTimerState(endsAtMs = 90_000).remainingMs(60_000))
        assertEquals(0L, SleepTimerState(endsAtMs = 90_000).remainingMs(100_000))
        assertNull(SleepTimerState(songsLeft = 1).remainingMs(0))
    }

    @Test fun volumeFallsSteadilyOverTheLastSeconds() {
        assertEquals(1f, SleepFade.factor(SleepFade.DURATION_MS + 1, usbHiFi = false), 0f)
        val steps = (10 downTo 0).map { SleepFade.factor(SleepFade.DURATION_MS * it / 10, usbHiFi = false) }
        steps.zipWithNext().forEach { (louder, quieter) -> assertTrue("$steps", quieter < louder) }
        // The service treats a volume of (almost) zero as a fault and restores it.
        assertTrue(steps.last() > 0.001f)
    }

    @Test fun usbHiFiIsNeverFaded() {
        assertEquals(1f, SleepFade.factor(0, usbHiFi = true), 0f)
    }

    @Test fun onlyTheLastCountedSongPausesAtItsEnd() {
        val counter = SleepCompletionCounter()
        assertFalse(counter.endsWithCurrentSong)
        counter.arm(2)
        assertFalse(counter.endsWithCurrentSong)
        counter.completed()
        assertTrue(counter.endsWithCurrentSong)
        counter.cancel()
        assertFalse(counter.endsWithCurrentSong)
    }
}
