package hires.vppdangngoan.vthiresaudio

import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import hires.vppdangngoan.vthiresaudio.feature.player.NeonSeekBar
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NeonSeekBarTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val seeks = mutableListOf<Long>()
    private val position = mutableLongStateOf(10_000)

    private fun show(duration: Long = 100_000) {
        compose.runOnUiThread {
            compose.activity.setContent {
                MaterialTheme {
                    NeonSeekBar("test-track", { position.longValue }, duration, false, false, true, { seeks += it })
                }
            }
        }
        compose.waitForIdle()
    }

    @Test fun tapSeeksToRequestedFractionOnce() {
        show()
        compose.onNodeWithContentDescription("Tiến trình ca khúc").performTouchInput {
            down(Offset(width * .75f, height / 2f)); up()
        }
        compose.runOnIdle { assertEquals(1, seeks.size); assertTrue(kotlin.math.abs(75_000L - seeks.single()) <= 700L) }
    }

    @Test fun holdingWhilePositionTicksThenDraggingCommitsOnlyOnRelease() {
        show()
        val bar = compose.onNodeWithContentDescription("Tiến trình ca khúc")
        bar.performTouchInput { down(center); advanceEventTime(700) }
        compose.runOnIdle { position.longValue = 15_000; assertTrue(seeks.isEmpty()) }
        bar.performTouchInput { moveTo(Offset(width * .9f, height / 2f)); up() }
        compose.runOnIdle { assertEquals(1, seeks.size); assertTrue(kotlin.math.abs(90_000L - seeks.single()) <= 700L) }
    }

    @Test fun cancelledDragDoesNotSeek() {
        show()
        compose.onNodeWithContentDescription("Tiến trình ca khúc").performTouchInput {
            down(center); moveTo(Offset(width * .8f, height / 2f)); cancel()
        }
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }

    @Test fun unknownDurationDisablesSeeking() {
        show(0)
        compose.onNodeWithContentDescription("Tiến trình ca khúc").assertIsNotEnabled().performTouchInput {
            down(center); up()
        }
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }

    @Test fun accessibilityCanSetProgress() {
        show()
        compose.onNodeWithContentDescription("Tiến trình ca khúc").performSemanticsAction(SemanticsActions.SetProgress) { it(.25f) }
        compose.runOnIdle { assertEquals(listOf(25_000L), seeks) }
    }
}
