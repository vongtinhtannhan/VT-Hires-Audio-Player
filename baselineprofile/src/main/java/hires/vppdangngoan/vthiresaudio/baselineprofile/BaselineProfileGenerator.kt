package hires.vppdangngoan.vthiresaudio.baselineprofile

import android.content.Intent
import android.net.Uri
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.filters.SdkSuppress
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import java.util.regex.Pattern
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Read-only journeys: capture existing content without playing, scanning or editing metadata. */
@RunWith(AndroidJUnit4::class)
@LargeTest
@SdkSuppress(minSdkVersion = 33)
class BaselineProfileGenerator {
    @get:Rule
    val baselineProfileRule = BaselineProfileRule()

    @Test
    fun startup() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
    ) {
        pressHome()
        startActivityAndWait()
        awaitNavigation()
    }

    @Test
    fun browseLibraryQueuePlayerAndSettings() = baselineProfileRule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = false,
    ) {
        pressHome()
        startActivityAndWait()
        awaitNavigation()
        scrollVisibleList()
        navigate("Thư viện|Library")
        scrollVisibleList()
        openRoute("queue")
        scrollVisibleList()
        openRoute("now-playing")
        navigate("Cài đặt|Settings")
        scrollVisibleList()
        navigate("Trang chủ|Home")
    }

    private fun MacrobenchmarkScope.awaitNavigation() {
        check(device.wait(Until.hasObject(By.text(Pattern.compile("Trang chủ|Home"))), TIMEOUT_MS)) {
            "Home navigation is unavailable. Unlock the device and resolve first-launch dialogs before capture."
        }
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.navigate(labels: String) {
        val selector = By.text(Pattern.compile(labels))
        check(device.wait(Until.hasObject(selector), TIMEOUT_MS)) { "Missing navigation: $labels" }
        // The last matching label belongs to the bottom navigation when a page title
        // has the same text. Compose exposes the clickable action on its parent.
        var target = device.findObjects(selector).last()
        repeat(4) {
            if (!target.isClickable) target.parent?.let { target = it }
        }
        check(target.isClickable) { "Navigation is not clickable: $labels" }
        target.click()
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.openRoute(route: String) {
        startActivityAndWait(Intent(Intent.ACTION_VIEW, Uri.parse("vthires://$route"))
            .setPackage(TARGET_PACKAGE))
        device.waitForIdle()
    }

    private fun MacrobenchmarkScope.scrollVisibleList() {
        // Empty screens can have no scrolling container. Never replace this with
        // arbitrary swipes across playback sliders or settings controls.
        repeat(2) {
            val list = device.findObject(By.scrollable(true)) ?: return
            list.setGestureMargin(device.displayWidth / 8)
            list.scroll(Direction.DOWN, 0.65f)
            device.waitForIdle()
        }
        device.findObject(By.scrollable(true))?.scroll(Direction.UP, 0.9f)
        device.waitForIdle()
    }

    private companion object {
        const val TARGET_PACKAGE = "hires.vppdangngoan.vthiresaudio"
        const val TIMEOUT_MS = 10_000L
    }
}
