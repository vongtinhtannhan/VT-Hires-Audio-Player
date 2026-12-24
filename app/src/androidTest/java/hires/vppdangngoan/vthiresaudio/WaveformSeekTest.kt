package hires.vppdangngoan.vthiresaudio

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import hires.vppdangngoan.vthiresaudio.feature.player.PlayerSeekBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class WaveformSeekTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun holdAndDragSeeksWhileThePositionKeepsMoving() {
        val position = mutableLongStateOf(10_000)
        val seeks = mutableListOf<Long>()
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme { PlayerSeekBar({ position.longValue }, 100_000, "track", { seeks += it }, Modifier.testTag("wave"), waveform = FloatArray(100) { .5f }) }
            }
        }
        val wave = compose.onNodeWithTag("wave")
        wave.performTouchInput { down(center) }
        repeat(8) {
            compose.runOnIdle { position.longValue += 100 }
            wave.performTouchInput { advanceEventTime(100) }
        }
        wave.performTouchInput { moveTo(Offset(width * .9f, height / 2f)); up() }
        compose.runOnIdle {
            assertEquals(1, seeks.size)
            assertTrue("sought to ${seeks.single()}", kotlin.math.abs(90_000L - seeks.single()) <= 1_000L)
        }
    }
}
