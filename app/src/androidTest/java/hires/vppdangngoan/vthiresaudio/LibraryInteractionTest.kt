package hires.vppdangngoan.vthiresaudio

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.closeSoftKeyboard
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryInteractionTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun groupsAndEmptySearchRemainUsableWithoutPager() {
        compose.onNodeWithText("Thư viện").performClick()
        compose.onNodeWithText("Thư mục").performClick()
        compose.onNodeWithText("Nghệ sĩ").performClick()
        compose.onNodeWithText("Bài hát").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Tìm kiếm").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("vt_no_match_20261027")
        compose.waitForIdle()
        closeSoftKeyboard()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Chưa có bài hát phù hợp").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Chưa có bài hát phù hợp").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextClearance()
    }
}
