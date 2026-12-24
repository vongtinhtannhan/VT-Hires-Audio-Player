package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel

/** UI-only state that must survive recomposition and configuration changes. */
class NowPlayingViewModel : ViewModel() {
    val lyricsStatus: MutableState<String> = mutableStateOf("")
}
