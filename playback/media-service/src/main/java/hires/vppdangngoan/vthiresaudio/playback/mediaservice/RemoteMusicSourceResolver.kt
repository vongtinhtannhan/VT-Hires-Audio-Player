package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.annotation.WorkerThread
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Resolves remote library URIs to local playback files without exposing credentials. */
object RemoteMusicSourceResolver {
    private const val MAX_CACHE_BYTES = 2L * 1024 * 1024 * 1024

    internal fun webDavRequest(context: Context, sourceId: Long, path: String): Request {
        val prefs = context.getSharedPreferences("remote_music_sources", Context.MODE_PRIVATE)
        val prefix = "source_${sourceId}_"
        val server = prefs.getString(prefix + "server", null)?.trim().orEmpty()
        val root = prefs.getString(prefix + "path", "").orEmpty()
        val username = prefs.getString(prefix + "username", "").orEmpty()
        require(server.isNotBlank()) { "Missing WebDAV source" }
        val password = decryptPassword(context, sourceId, prefs.getString(prefix + "password", null))
        return Request.Builder().url(buildUrl(server, root, path))
            .apply { if (username.isNotBlank()) header("Authorization", Credentials.basic(username, password)) }.build()
    }

    private fun buildUrl(server: String, root: String, path: String): String {
        val raw = server.let { if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it" }
        val base = raw.toHttpUrl()
        require(path.split('/').none { it == ".." || it == "." }) { "Invalid WebDAV path" }
        val segments = (root.trim('/') + "/" + path.trim('/')).split('/')
            .filter { it.isNotBlank() }
        return base.newBuilder().encodedPath(
            base.encodedPath.trimEnd('/') + "/" + segments.joinToString("/") { Uri.encode(it) },
        ).build().toString()
    }

    private fun decryptPassword(context: Context, id: Long, value: String?): String = runCatching {
        if (value.isNullOrBlank()) return ""
        val encoded = value.removePrefix("ks:").removePrefix("sw:")
        val bytes = Base64.decode(encoded, Base64.NO_WRAP)
        val key = if (value.startsWith("sw:")) softwareKey(context) else {
            KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                .getKey("hires_remote_$id", null) ?: return ""
        }
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, 12))
        }.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }.getOrDefault("")

    private fun softwareKey(context: Context): javax.crypto.SecretKey {
        val file = File(context.noBackupFilesDir, "remote-source.key")
        val bytes = if (file.exists() && file.length() == 32L) file.readBytes() else ByteArray(32).also {
            SecureRandom().nextBytes(it)
            file.parentFile?.mkdirs()
            file.writeBytes(it)
        }
        return SecretKeySpec(bytes, "AES")
    }

}
