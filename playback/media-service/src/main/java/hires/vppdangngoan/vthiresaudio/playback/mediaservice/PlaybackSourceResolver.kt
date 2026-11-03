package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeDownloadManager
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromePlaybackAuth
import android.util.Base64
import jcifs.context.SingletonContext
import jcifs.smb.NtlmPasswordAuthenticator
import jcifs.smb.SmbFile
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

@Suppress("UNUSED_PARAMETER")
suspend fun resolvePlaybackUri(context: Context, uri: String): String = uri

internal suspend fun resolvePlaybackDataUri(context: Context, uri: String): String {
    if (uri.startsWith("navidrome://") && hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeIdentity.parse(uri) == null) {
        val canonical = hires.vppdangngoan.vthiresaudio.source.navidrome.canonicalNavidromeUri(context, uri)
        return resolvePlaybackDataUri(context, canonical)
    }
    smartCachedFile(context, uri)?.let { return it.toURI().toString() }

    // Handle SMB/WebDAV URIs
    when {
        uri.startsWith("smb://") -> {
            return uri // StreamingRemoteDataSource reads the requested range directly.
        }
        uri.startsWith("webdav://") -> {
            return uri // Authenticated range reads are handled by StreamingRemoteDataSource.
        }
        uri.startsWith("navidrome://") -> {
            val trackId = uri.removePrefix("navidrome://")
            NavidromeDownloadManager(context).cachedFile(trackId, requireOriginal = strictOriginalRequired(context))?.let { return it.toURI().toString() }
            return NavidromePlaybackAuth.streamUrl(context, trackId, NavidromeStreamingSettings.quality(context)) ?: uri
        }
    }

    return uri
}

private val playbackSmbContext: jcifs.CIFSContext by lazy {
    val properties = java.util.Properties().apply {
        setProperty("jcifs.smb.client.connTimeout", "10000")
        setProperty("jcifs.smb.client.responseTimeout", "15000")
        setProperty("jcifs.smb.client.soTimeout", "15000")
        setProperty("jcifs.smb.client.maxRequestRetries", "1")
    }
    jcifs.context.BaseContext(jcifs.config.PropertyConfiguration(properties))
}

internal fun smbRemoteFile(context: Context, uri: String): SmbFile {
    val sourceId = requireNotNull(uri.removePrefix("smb://").substringBefore('/').toLongOrNull())
    val path = uri.removePrefix("smb://").substringAfter('/', "").trim('/').takeIf { it.isNotBlank() } ?: error("Empty SMB path")
    val prefs = context.getSharedPreferences("remote_music_sources", Context.MODE_PRIVATE)
    val prefix = "source_${sourceId}_"
    val server = prefs.getString(prefix + "server", null)?.trim().orEmpty()
    val share = prefs.getString(prefix + "share", null)?.trim('/').orEmpty()
    val root = prefs.getString(prefix + "path", "").orEmpty().trim('/')
    val username = prefs.getString(prefix + "username", "").orEmpty()
    val domain = prefs.getString(prefix + "domain", "").orEmpty()
    require(server.isNotBlank() && share.isNotBlank()) { "Missing SMB source" }
    val password = decryptRemotePassword(context, sourceId, prefs.getString(prefix + "password", null))
    val auth = playbackSmbContext.withCredentials(NtlmPasswordAuthenticator(domain, username, password))
    val remoteUrl = smbPlaybackUrl(server, share, root, path)
    return SmbFile(remoteUrl, auth)
}

private fun decryptRemotePassword(context: Context, id: Long, value: String?): String = runCatching {
    if (value.isNullOrBlank()) return ""
    val encoded = value.removePrefix("ks:").removePrefix("sw:")
    val bytes = Base64.decode(encoded, Base64.NO_WRAP)
    val key = if (value.startsWith("sw:")) softwareKey(context) else {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keyStore.getKey("hires_remote_$id", null) ?: return ""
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

private fun smartCachedFile(context: Context, uri: String): java.io.File? {
    val name = java.security.MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }
    return java.io.File(context.filesDir, "smart-cache/$name.audio").takeIf {
        it.exists() && it.length() > 0 && (!strictOriginalRequired(context) || !uri.startsWith("navidrome://") || NavidromeDownloadManager.hasOriginalRequest(it))
    }
}

private fun strictOriginalRequired(context: Context): Boolean =
    context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE).let {
        it.getBoolean(UsbAudioPolicy.KEY_HIFI, false) && it.getBoolean(UsbAudioPolicy.KEY_STRICT, false)
    }

