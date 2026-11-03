package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import java.net.URLEncoder

internal fun smbPlaybackUrl(server: String, share: String, root: String, path: String): String {
    val host = server.trim().removePrefix("smb://").removePrefix("SMB://").trim('/')
    val segments = listOf(share.trim('/'), root.trim('/'), path.trim('/'))
        .filter { it.isNotBlank() }.flatMap { it.split('/') }.filter { it.isNotBlank() }
    return "smb://$host/" + segments.joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20").replace("%7E", "~")
    }
}
