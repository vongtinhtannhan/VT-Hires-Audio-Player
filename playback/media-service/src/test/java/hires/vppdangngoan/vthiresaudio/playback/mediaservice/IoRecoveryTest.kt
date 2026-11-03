package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import hires.vppdangngoan.vthiresaudio.core.common.DiagnosticLog
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeCredentialVault
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IoRecoveryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test fun unavailableKeystoreDoesNotCrashLoadingSettings() {
        val preferences = context.getSharedPreferences("navidrome_settings", Context.MODE_PRIVATE)
        preferences.edit().clear().putString("server", "https://example.invalid")
            .putString("username", "test-user").putString("password_v2", "ks:invalid-ciphertext").commit()
        // A fresh process has no session password; Robolectric has no AndroidKeyStore provider.
        NavidromeCredentialVault.javaClass.getDeclaredField("sessionPassword").apply { isAccessible = true }.set(null, null)
        val credentials = NavidromeCredentialVault.load(context)
        assertEquals("https://example.invalid", credentials.server)
        assertEquals("", credentials.password)
    }

    @Test fun queuedLogReadsAndClearAreOrderedAndSecretsAreRedacted() {
        DiagnosticLog.clear(context)
        DiagnosticLog.record(context, "test", "https://example.invalid/?token=url-secret token=plain-secret")
        DiagnosticLog.record(context, "test", "Authorization: Bearer bearer-secret")
        DiagnosticLog.record(context, "test", "{\"password\":\"quoted-secret\"}")
        val text = DiagnosticLog.read(context)
        assertFalse(text.contains("url-secret"))
        assertFalse(text.contains("plain-secret"))
        assertFalse(text.contains("bearer-secret"))
        assertFalse(text.contains("quoted-secret"))
        assertTrue(text.contains("[redacted]"))
        DiagnosticLog.clear(context)
        assertEquals("", DiagnosticLog.read(context))
        DiagnosticLog.record(context, "test", "after-clear")
        assertTrue(DiagnosticLog.read(context).contains("after-clear"))
    }

    @Test fun logRetainsAtMostEightyBoundedEntries() {
        DiagnosticLog.clear(context)
        repeat(81) { DiagnosticLog.record(context, "test", "event-$it " + "x".repeat(300)) }
        val text = DiagnosticLog.read(context)
        assertTrue(text.length <= 12000)
        assertTrue(text.lines().size <= 80)
        assertTrue(text.contains("event-80"))
        assertFalse(text.contains("event-0 "))
    }
}
