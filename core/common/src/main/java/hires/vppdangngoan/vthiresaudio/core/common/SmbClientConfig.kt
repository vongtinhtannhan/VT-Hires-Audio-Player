package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context

/**
 * jCIFS-ng settings shared by library scanning and playback, so both talk to a share the same way.
 *
 * By default the client never negotiates SMB1 (no NTLMv1/SMB1 downgrade, the protocol behind
 * EternalBlue-style attacks) and asks for message signing whenever the server supports it, which
 * stops a man in the middle from altering traffic. Some very old NAS firmware only speaks SMB1; the
 * user can allow it explicitly in the SMB settings.
 */
object SmbClientConfig {
    const val PREF_ALLOW_LEGACY = "smb_allow_legacy"

    fun allowLegacy(context: Context): Boolean =
        context.applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).getBoolean(PREF_ALLOW_LEGACY, false)

    fun setAllowLegacy(context: Context, allow: Boolean) {
        context.applicationContext.getSharedPreferences("app_preferences", Context.MODE_PRIVATE).edit().putBoolean(PREF_ALLOW_LEGACY, allow).apply()
    }

    /** Security-related jCIFS properties; callers add their own timeouts. */
    fun securityProperties(allowLegacy: Boolean): Map<String, String> = mapOf(
        "jcifs.smb.client.minVersion" to if (allowLegacy) "SMB1" else "SMB202",
        "jcifs.smb.client.disableSMB1" to (!allowLegacy).toString(),
        "jcifs.smb.client.signingPreferred" to "true",
    )

    private val authenticationFailure = Regex("logon|password|credential|access.?denied|authenticat|STATUS_ACCOUNT|bad.?network.?name|not found|no such", RegexOption.IGNORE_CASE)
    private val connectionFailure = Regex("negotiat|dialect|protocol|connection (reset|refused|closed)|failed to connect|unable to connect|timed? ?out|end of stream|broken pipe|unexpected", RegexOption.IGNORE_CASE)

    /**
     * A hint for connection-level failures when SMB1 is disabled, because that is the usual cause with an
     * old NAS. Null for wrong passwords or paths, where the hint would only mislead.
     */
    fun legacyHint(error: Throwable?, allowLegacy: Boolean, vietnamese: Boolean): String? {
        if (allowLegacy || error == null) return null
        val text = generateSequence(error) { it.cause }.take(6).joinToString(" | ") { "${it.javaClass.simpleName} ${it.message.orEmpty()}" }
        if (authenticationFailure.containsMatchIn(text) || !connectionFailure.containsMatchIn(text)) return null
        return if (vietnamese) "Nếu máy chủ rất cũ và chỉ hỗ trợ SMB1, bật “Cho phép SMB1” trong cài đặt SMB (kém an toàn hơn)."
        else "If the server is very old and only supports SMB1, turn on “Allow SMB1” in the SMB settings (less secure)."
    }
}
