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

@Volatile private var cachedSmbContext: Pair<Boolean, jcifs.CIFSContext>? = null

/** One shared context per SMB1 policy, rebuilt when the user changes that setting. */
private fun playbackSmbContext(context: Context): jcifs.CIFSContext {
    val allowLegacy = hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig.allowLegacy(context)
    cachedSmbContext?.takeIf { it.first == allowLegacy }?.let { return it.second }
    return synchronized(PlaybackSourceResolverLock) {
        cachedSmbContext?.takeIf { it.first == allowLegacy }?.second ?: run {
            val properties = java.util.Properties().apply {
                setProperty("jcifs.smb.client.connTimeout", "10000")
                setProperty("jcifs.smb.client.responseTimeout", "15000")
                setProperty("jcifs.smb.client.soTimeout", "15000")
                setProperty("jcifs.smb.client.maxRequestRetries", "1")
                hires.vppdangngoan.vthiresaudio.core.common.SmbClientConfig.securityProperties(allowLegacy).forEach { (key, value) -> setProperty(key, value) }
            }
            jcifs.context.BaseContext(jcifs.config.PropertyConfiguration(properties)).also { cachedSmbContext = allowLegacy to it }
        }
    }
}

private object PlaybackSourceResolverLock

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
    val password = hires.vppdangngoan.vthiresaudio.core.common.RemoteSecretCodec.decrypt(context, sourceId, prefs.getString(prefix + "password", null))
    val auth = playbackSmbContext(context).withCredentials(NtlmPasswordAuthenticator(domain, username, password))
    val remoteUrl = smbPlaybackUrl(server, share, root, path)
    return SmbFile(remoteUrl, auth)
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

