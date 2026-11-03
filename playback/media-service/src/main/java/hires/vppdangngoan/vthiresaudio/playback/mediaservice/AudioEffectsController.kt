package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.media.audiofx.Equalizer

/** Owns audio effects for one player session and releases them safely. */
class AudioEffectsController {
    private var equalizer: Equalizer? = null

    fun attach(audioSessionId: Int, enabled: Boolean, levels: ShortArray = shortArrayOf()) {
        release()
        if (!enabled || audioSessionId == 0) return
        runCatching {
            // Owned before configuring, so a rejected band level cannot leak the native effect.
            val effect = Equalizer(0, audioSessionId).also { equalizer = it }
            levels.forEachIndexed { index, level ->
                if (index < effect.numberOfBands) effect.setBandLevel(index.toShort(), level)
            }
            effect.enabled = true
        }.onFailure { release() }
    }

    fun setEnabled(enabled: Boolean) { runCatching { equalizer?.enabled = enabled } }

    companion object {
        fun presetLevels(name: String): ShortArray = when (name.lowercase()) {
            "bass" -> shortArrayOf(900, 700, 400, 100, 0)
            "vocal" -> shortArrayOf(-200, 100, 500, 700, 400)
            else -> shortArrayOf(0, 0, 0, 0, 0)
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
    }
}
