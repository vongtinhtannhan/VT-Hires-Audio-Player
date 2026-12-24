package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import hires.vppdangngoan.vthiresaudio.core.common.AppLanguage

/** Provided by the activity, so changing the language redraws every screen at once. */
val LocalVietnamese = staticCompositionLocalOf<Boolean?> { null }

/** Text in the language chosen in the app's settings. */
@Composable
@ReadOnlyComposable
fun tr(vi: String, en: String): String = if (LocalVietnamese.current ?: AppLanguage.isVietnamese(LocalContext.current)) vi else en
