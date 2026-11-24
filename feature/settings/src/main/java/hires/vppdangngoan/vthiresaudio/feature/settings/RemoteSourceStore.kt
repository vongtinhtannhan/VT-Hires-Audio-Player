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


    private fun encrypt(id: Long, value: String): String =
        hires.vppdangngoan.vthiresaudio.core.common.RemoteSecretCodec.encrypt(appContext, id, value)

    private fun decrypt(id: Long, value: String?): String =
        hires.vppdangngoan.vthiresaudio.core.common.RemoteSecretCodec.decrypt(appContext, id, value)


    companion object { private val sessionPasswords = java.util.concurrent.ConcurrentHashMap<Long, String>() }
}
