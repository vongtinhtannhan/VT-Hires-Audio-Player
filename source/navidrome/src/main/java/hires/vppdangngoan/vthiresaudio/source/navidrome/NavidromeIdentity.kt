package hires.vppdangngoan.vthiresaudio.source.navidrome

import java.net.URI
import java.net.URLEncoder
import java.net.URLDecoder
import java.security.MessageDigest

/** A song ID is only meaningful within one server and account. */
object NavidromeIdentity {
    fun server(server: String): String {
        val uri = URI(server.trim().trimEnd('/'))
        require(uri.scheme.equals("https", true) || uri.scheme.equals("http", true))
        require(!uri.host.isNullOrBlank() && uri.userInfo == null && uri.fragment == null)
        return URI(uri.scheme.lowercase(), null, uri.host.lowercase(),
            if ((uri.scheme.equals("https", true) && uri.port == 443) || (uri.scheme.equals("http", true) && uri.port == 80)) -1 else uri.port,
            uri.path.trimEnd('/'), uri.query, null).toASCIIString()
    }

    fun namespace(server: String, username: String): String = MessageDigest.getInstance("SHA-256")
        .digest((server(server) + "\n" + username.trim()).toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }

    fun payload(server: String, username: String, id: String): String {
        val decoded = parse(id)
        if (decoded != null) {
            require(decoded.first == namespace(server, username)) { "Navidrome account changed; select a song from the current source" }
            return id.removePrefix("navidrome://")
        }
        require(id.isNotBlank() && !id.contains('/')) { "Invalid Navidrome song ID" }
        return namespace(server, username) + "/" + URLEncoder.encode(id, "UTF-8")
    }

    fun uri(server: String, username: String, id: String): String = "navidrome://" + payload(server, username, id)
    fun parse(value: String): Pair<String, String>? {
        val payload = value.removePrefix("navidrome://")
        val owner = payload.substringBefore('/')
        if (!owner.matches(Regex("[a-f0-9]{64}")) || '/' !in payload) return null
        val id = runCatching { URLDecoder.decode(payload.substringAfter('/'), "UTF-8") }.getOrNull()
            ?.takeIf { it.isNotBlank() && '/' !in it } ?: return null
        return owner to id
    }

    fun remoteId(server: String, username: String, value: String): String {
        val parsed = parse(value) ?: error("Unscoped Navidrome song; sync the library again")
        require(parsed.first == namespace(server, username)) { "Song belongs to another Navidrome account" }
        return parsed.second
    }

    fun legacyBackupUri(server: String, username: String, value: String, alias: String?): String {
        if (!value.startsWith("navidrome://") || parse(value) != null) return value
        val owner = alias?.let(::parse)
        require(owner != null && owner.first == namespace(server, username) && owner.second == value.removePrefix("navidrome://")) {
            "Legacy backup does not match the known Navidrome source; existing data has been preserved"
        }
        return requireNotNull(alias)
    }
}
