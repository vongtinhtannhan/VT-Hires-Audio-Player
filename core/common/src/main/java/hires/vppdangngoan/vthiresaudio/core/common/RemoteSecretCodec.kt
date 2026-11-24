package hires.vppdangngoan.vthiresaudio.core.common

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

/**
 * Single implementation of the SMB/WebDAV password encryption shared by Settings and playback.
 * Stored form: `ks:<base64(iv+ciphertext)>` (AndroidKeyStore key `hires_remote_<id>`) or
 * `sw:<...>` (software key in the no-backup directory, for vendor builds with a broken KeyStore).
 */
object RemoteSecretCodec {
    private const val SOFTWARE_KEY_FILE = "remote-source.key"

    fun encrypt(context: Context, sourceId: Long, value: String): String =
        runCatching { "ks:" + seal(value, keystoreKey("hires_remote_$sourceId", create = true)!!) }
            .getOrElse { "sw:" + seal(value, softwareKey(context)) }

    /** The plain password, or an empty string when it cannot be decrypted. */
    fun decrypt(context: Context, sourceId: Long, stored: String?): String = runCatching {
        if (stored.isNullOrBlank()) return@runCatching ""
        val software = stored.startsWith("sw:")
        val bytes = Base64.decode(stored.removePrefix("ks:").removePrefix("sw:"), Base64.NO_WRAP)
        val key = if (software) softwareKey(context)
        else keystoreKey("hires_remote_$sourceId", create = false) ?: return@runCatching ""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12), Charsets.UTF_8)
    }.getOrDefault("")

    private fun seal(value: String, key: SecretKey): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun keystoreKey(alias: String, create: Boolean): SecretKey? {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(128)
                    .build(),
            )
        }.generateKey()
    }

    @Synchronized
    private fun softwareKey(context: Context): SecretKey {
        val file = File(context.applicationContext.noBackupFilesDir, SOFTWARE_KEY_FILE)
        val bytes = if (file.exists() && file.length() == 32L) file.readBytes() else ByteArray(32).also {
            SecureRandom().nextBytes(it)
            file.parentFile?.mkdirs()
            file.writeBytes(it)
        }
        return SecretKeySpec(bytes, "AES")
    }
}
