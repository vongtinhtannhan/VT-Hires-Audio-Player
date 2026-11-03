package hires.vppdangngoan.vthiresaudio.feature.settings

import android.content.Context
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import java.io.File
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class RemoteSourceConfig(
    val sourceId: Long,
    val type: String,
    val name: String,
    val server: String,
    val share: String = "",
    val path: String = "",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
)

class RemoteSourceStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = context.getSharedPreferences("remote_music_sources", Context.MODE_PRIVATE)

    fun save(config: RemoteSourceConfig) {
        val prefix = "source_${config.sourceId}_"
        prefs.edit()
            .putString(prefix + "type", config.type)
            .putString(prefix + "name", config.name)
            .putString(prefix + "server", config.server)
            .putString(prefix + "share", config.share)
            .putString(prefix + "path", config.path)
            .putString(prefix + "username", config.username)
            .putString(prefix + "password", encrypt(config.sourceId, config.password))
            .putString(prefix + "domain", config.domain)
            .apply()
        sessionPasswords[config.sourceId] = config.password
    }

    fun load(sourceId: Long): RemoteSourceConfig? {
        val prefix = "source_${sourceId}_"
        val type = prefs.getString(prefix + "type", null) ?: return null
        return RemoteSourceConfig(
            sourceId, type, prefs.getString(prefix + "name", "") ?: "",
            prefs.getString(prefix + "server", "") ?: "", prefs.getString(prefix + "share", "") ?: "",
            prefs.getString(prefix + "path", "") ?: "", prefs.getString(prefix + "username", "") ?: "",
            decrypt(sourceId, prefs.getString(prefix + "password", null)).ifBlank { sessionPasswords[sourceId].orEmpty() },
            prefs.getString(prefix + "domain", "") ?: "",
        )
    }

    fun delete(sourceId: Long) {
        val prefix = "source_${sourceId}_"
        prefs.edit().also { editor -> prefs.all.keys.filter { it.startsWith(prefix) }.forEach(editor::remove) }.apply()
        sessionPasswords.remove(sourceId)
    }

    private fun key(alias: String): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(128).build())
        }.generateKey()
    }

    private fun encrypt(id: Long, value: String): String = runCatching {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key("hires_remote_$id"))
        Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray()), Base64.NO_WRAP)
    }.map { "ks:$it" }.getOrElse {
        sessionPasswords[id] = value
        "sw:${encryptWithSoftwareKey(value)}"
    }

    private fun decrypt(id: Long, value: String?): String = runCatching {
        if (value.isNullOrBlank()) return@runCatching ""
        val encoded = value.removePrefix("ks:").removePrefix("sw:")
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val secret = if (value.startsWith("sw:")) softwareKey() else key("hires_remote_$id")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, bytes, 0, 12))
        String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }.getOrDefault("")

    private fun softwareKey(): SecretKey {
        val file = File(appContext.noBackupFilesDir, "remote-source.key")
        val bytes = if (file.exists() && file.length() == 32L) file.readBytes() else ByteArray(32).also(SecureRandom()::nextBytes).also { file.parentFile?.mkdirs(); file.writeBytes(it) }
        return SecretKeySpec(bytes, "AES")
    }

    private fun encryptWithSoftwareKey(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, softwareKey()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    companion object { private val sessionPasswords = java.util.concurrent.ConcurrentHashMap<Long, String>() }
}
