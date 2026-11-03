package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class NavidromeCredentials(
    val server: String,
    val username: String,
    val password: String,
)

/**
 * One credential implementation shared by Settings, WorkManager and PlaybackService.
 * AndroidKeyStore is preferred. A key in the app-private no-backup directory is used
 * on vendor head units whose broken KeyStore implementation cannot create AES keys.
 */
object NavidromeCredentialVault {
    private const val PREFS = "navidrome_settings"
    private const val KEY_ALIAS = "hires_navidrome_password"
    private const val PASSWORD = "password_v2"
    private const val LEGACY_PASSWORD = "password"
    private const val KEYSTORE_PREFIX = "ks:"
    private const val SOFTWARE_PREFIX = "sw:"
    private const val SOFTWARE_KEY_FILE = "navidrome-credential.key"

    @Volatile private var sessionPassword: String? = null

    @Synchronized
    fun load(context: Context): NavidromeCredentials {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val server = prefs.getString("server", null)
        if (server.isNullOrBlank()) {
            return NavidromeCredentials("", "", "")
        }
        val encrypted = prefs.getString(PASSWORD, null) ?: prefs.getString(LEGACY_PASSWORD, null)
        val username = prefs.getString("username", "").orEmpty()
        rememberLegacyOwner(context, server, username)
        val password = decrypt(appContext, encrypted).orEmpty()
            .ifBlank { sessionPassword.orEmpty() }
        if (password.isNotBlank()) sessionPassword = password
        return NavidromeCredentials(server, username, password)
    }

    @Synchronized
    fun save(context: Context, server: String, username: String, password: String): Result<Unit> = runCatching {
        val appContext = context.applicationContext
        val previous = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        rememberLegacyOwner(appContext, previous.getString("server", "").orEmpty(), previous.getString("username", "").orEmpty())
        sessionPassword = password
        val encrypted = runCatching { KEYSTORE_PREFIX + encrypt(password, androidKey()) }
            .getOrElse { SOFTWARE_PREFIX + encrypt(password, softwareKey(appContext)) }
        check(
            appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("server", server.trim())
                .putString("username", username.trim())
                .putString(PASSWORD, encrypted)
                .remove(LEGACY_PASSWORD)
                .commit()
        ) { "Could not persist Navidrome settings" }
    }

    fun password(context: Context): String = load(context).password

    private fun rememberLegacyOwner(context: Context, server: String, username: String) {
        if (server.isBlank() || username.isBlank()) return
        val normalized = runCatching { NavidromeIdentity.server(server) }.getOrNull() ?: return
        val owners = context.getSharedPreferences("navidrome_legacy_owners", Context.MODE_PRIVATE)
        if (!owners.contains(normalized)) owners.edit().putString(normalized, NavidromeIdentity.namespace(server, username)).commit()
    }

    fun ownsLegacySource(context: Context, server: String, username: String): Boolean =
        context.getSharedPreferences("navidrome_legacy_owners", Context.MODE_PRIVATE)
            .getString(NavidromeIdentity.server(server), null) == NavidromeIdentity.namespace(server, username)

    private fun decrypt(context: Context, encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        // Key lookup itself can fail on vendor devices or after a key is invalidated.
        // Include it in the recovery boundary so Settings can always reopen.
        return runCatching { when {
            encoded.startsWith(KEYSTORE_PREFIX) -> decryptPayload(encoded.removePrefix(KEYSTORE_PREFIX), androidKey())
            encoded.startsWith(SOFTWARE_PREFIX) -> decryptPayload(encoded.removePrefix(SOFTWARE_PREFIX), softwareKey(context))
            else -> runCatching { decryptPayload(encoded, androidKey()) }.getOrNull() // v1 migration
        } }.getOrNull()
    }

    private fun androidKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(128)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    private fun softwareKey(context: Context): SecretKey {
        val file = File(context.noBackupFilesDir, SOFTWARE_KEY_FILE)
        val bytes = if (file.exists() && file.length() == 32L) {
            file.readBytes()
        } else {
            ByteArray(32).also(SecureRandom()::nextBytes).also { generated ->
                file.parentFile?.mkdirs()
                file.writeBytes(generated)
            }
        }
        return SecretKeySpec(bytes, "AES")
    }

    private fun encrypt(value: String, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decryptPayload(encoded: String, key: SecretKey): String? = runCatching {
        val payload = Base64.decode(encoded, Base64.NO_WRAP)
        require(payload.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload, 0, 12))
        }
        cipher.doFinal(payload, 12, payload.size - 12).toString(Charsets.UTF_8)
    }.getOrNull()
}
