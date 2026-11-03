package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeCredentialVault

data class NavidromeSavedSettings(val server: String, val username: String, val password: String)

class NavidromeCredentialStore(private val context: Context) {

    fun load(): NavidromeSavedSettings {
        val saved = NavidromeCredentialVault.load(context)
        return NavidromeSavedSettings(saved.server, saved.username, saved.password)
    }

    /**
     * Some vendor Android head units expose AndroidKeyStore but throw while
     * generating a key. Never let that vendor failure terminate the Activity.
     */
    fun save(server: String, username: String, password: String): Result<Unit> =
        NavidromeCredentialVault.save(context, server, username, password)

    fun passwordForBackgroundWork(): String = NavidromeCredentialVault.password(context)
}
