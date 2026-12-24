package hires.vppdangngoan.vthiresaudio

import androidx.navigation.NavController

/** Pages that lie on top of a tab and are never kept with it. */
private val OVERLAYS = listOf("now-playing", "queue", "lyrics")
private val TABS = listOf("library", "statistics", "settings")

private fun NavController.has(route: String) = runCatching { getBackStackEntry(route) }.isSuccess

/** The tab the current page was opened from; Home lies under every other tab. */
internal fun NavController.currentTab(): String = TABS.firstOrNull(::has) ?: "home"

/**
 * A tap in the bottom bar. Every tab keeps its page and scroll position while another one is open;
 * tapping the tab that is already open returns to its first page. Now Playing is opened on top
 * of the current tab, so Back leads to where the listener was.
 */
internal fun NavController.openTab(path: String) {
    if (path == "now-playing") {
        if (!popBackStack(path, inclusive = false)) navigate(path) { launchSingleTop = true }
        return
    }
    OVERLAYS.forEach { popBackStack(it, inclusive = true) }
    when (path) {
        currentTab() -> popBackStack(path, inclusive = false)
        "home" -> popBackStack("home", inclusive = false, saveState = true)
        else -> navigate(path) {
            launchSingleTop = true
            restoreState = true
            popUpTo("home") { saveState = true }
        }
    }
}
