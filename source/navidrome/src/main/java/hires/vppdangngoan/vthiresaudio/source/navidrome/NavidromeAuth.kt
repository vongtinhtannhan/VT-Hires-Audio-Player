package hires.vppdangngoan.vthiresaudio.source.navidrome

import java.security.MessageDigest
import java.util.UUID
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class SubsonicCredentials(val salt: String, val token: String)

enum class NavidromeStreamQuality(val format: String, val maxBitRate: Int?) {
    ORIGINAL("raw", null),
    AAC_128("aac", 128),
}

fun subsonicCredentials(password: String): SubsonicCredentials {
    val salt = UUID.randomUUID().toString().replace("-", "").take(16)
    val digest = MessageDigest.getInstance("MD5").digest((password + salt).toByteArray())
    return SubsonicCredentials(salt, digest.joinToString("") { "%02x".format(it) })
}

fun navidromeStreamUrl(server: String, username: String, password: String, trackId: String,
    quality: NavidromeStreamQuality = NavidromeStreamQuality.ORIGINAL): String {
    val credentials = subsonicCredentials(password)
    fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
    val bitrate = quality.maxBitRate?.let { "&maxBitRate=$it" }.orEmpty()
    return "${server.trimEnd('/')}/rest/stream.view?u=${encode(username)}&t=${credentials.token}&s=${credentials.salt}&id=${encode(trackId)}&v=1.16.1&c=vthires-audio&format=${quality.format}$bitrate"
}

fun navidromeCoverUrl(server: String, username: String, password: String, coverArtId: String): String {
    val credentials = subsonicCredentials(password)
    fun encode(value: String) = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
    return "${server.trimEnd('/')}/rest/getCoverArt.view?u=${encode(username)}&t=${credentials.token}&s=${credentials.salt}&id=${encode(coverArtId)}&v=1.16.1&c=vthires-audio"
}
