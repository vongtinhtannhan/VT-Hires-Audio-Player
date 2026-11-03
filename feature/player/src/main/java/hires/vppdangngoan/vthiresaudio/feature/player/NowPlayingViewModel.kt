package hires.vppdangngoan.vthiresaudio.feature.player

import androidx.lifecycle.ViewModel
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI-only state that must survive recomposition and configuration changes. */
class NowPlayingViewModel : ViewModel() {
    private val _waveformSeeking = MutableStateFlow(false)
    val waveformSeeking: StateFlow<Boolean> = _waveformSeeking.asStateFlow()

    private val _waveformPreviewPosition = MutableStateFlow<Long?>(null)
    val waveformPreviewPosition: StateFlow<Long?> = _waveformPreviewPosition.asStateFlow()

    val lyricsStatus: MutableState<String> = mutableStateOf("")

    fun setWaveformSeeking(value: Boolean) { _waveformSeeking.value = value }
    fun setWaveformPreviewPosition(value: Long?) { _waveformPreviewPosition.value = value }
    fun setLyricsStatus(value: String) { lyricsStatus.value = value }
    fun clearLyricsStatus() { lyricsStatus.value = "" }
}
