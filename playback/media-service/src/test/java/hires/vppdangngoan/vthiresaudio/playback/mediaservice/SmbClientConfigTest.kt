package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig
import java.io.IOException
import java.util.Properties
import jcifs.DialectVersion
import jcifs.config.PropertyConfiguration
import jcifs.context.BaseContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class SmbClientConfigTest {
    private fun contextWith(allowLegacy: Boolean) = BaseContext(PropertyConfiguration(Properties().apply {
        SmbClientConfig.securityProperties(allowLegacy).forEach { (key, value) -> setProperty(key, value) }
    }))

    @Test fun defaultRefusesSmb1AndPrefersSigningAsJcifsActuallyReadsIt() {
        val config = contextWith(allowLegacy = false).config
        assertEquals(DialectVersion.SMB202, config.minimumVersion)
        assertTrue(config.isSigningEnabled)
        assertFalse(config.isSigningEnforced) // enforcing would lock out NAS that merely support signing
    }

    @Test fun legacyOptInAllowsSmb1Again() {
        assertEquals(DialectVersion.SMB1, contextWith(allowLegacy = true).config.minimumVersion)
    }

    @Test fun legacyIsOffUntilTheUserTurnsItOnAndThenPersists() {
        val app = RuntimeEnvironment.getApplication()
        app.getSharedPreferences("app_preferences", 0).edit().clear().commit()
        assertFalse(SmbClientConfig.allowLegacy(app))
        SmbClientConfig.setAllowLegacy(app, true)
        assertTrue(SmbClientConfig.allowLegacy(app))
    }

    @Test fun connectionLevelFailureGetsTheSmb1HintWhileLegacyIsOff() {
        val hint = SmbClientConfig.legacyHint(IOException("Failed to connect: 10.0.0.2"), false, vietnamese = false)
        assertNotNull(hint)
        assertTrue(hint!!.contains("SMB1"))
        assertNotNull(SmbClientConfig.legacyHint(IOException("Connection reset"), false, vietnamese = true))
        assertNotNull(SmbClientConfig.legacyHint(RuntimeException("outer", IOException("Could not negotiate dialect")), false, vietnamese = false))
    }

    @Test fun wrongPasswordOrShareNeverGetsTheMisleadingHint() {
        assertNull(SmbClientConfig.legacyHint(IOException("Logon failure: unknown user name or bad password"), false, false))
        assertNull(SmbClientConfig.legacyHint(IOException("NT_STATUS_ACCESS_DENIED"), false, false))
        assertNull(SmbClientConfig.legacyHint(IOException("The network name cannot be found"), false, false))
        assertNull(SmbClientConfig.legacyHint(IOException("Something unrelated"), false, false))
        assertNull(SmbClientConfig.legacyHint(null, false, false))
    }

    @Test fun noHintOnceSmb1IsAlreadyAllowed() {
        assertNull(SmbClientConfig.legacyHint(IOException("Failed to connect"), true, false))
    }
}
