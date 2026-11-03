package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.content.Context
object NavidromePlaybackAuth {
    fun streamUrl(context: Context, trackId: String, quality: NavidromeStreamQuality = NavidromeStreamQuality.ORIGINAL): String? {
        val saved = NavidromeCredentialVault.load(context)
        if (saved.server.isBlank() || saved.username.isBlank() || saved.password.isBlank() || trackId.isBlank()) return null
        val remoteId = NavidromeIdentity.remoteId(saved.server, saved.username, trackId)
        return navidromeStreamUrl(saved.server, saved.username, saved.password, remoteId, quality)
    }
}
