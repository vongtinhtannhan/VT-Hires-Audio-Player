package hires.vppdangngoan.vthiresaudio.feature.settings

import okhttp3.HttpUrl

internal fun webDavResource(base: HttpUrl, request: HttpUrl, href: String): HttpUrl {
    val url = requireNotNull(request.resolve(href.trim())) { "Invalid WebDAV href" }
    require(url.scheme == base.scheme && url.host == base.host && url.port == base.port &&
        url.username.isEmpty() && url.password.isEmpty()) { "WebDAV href points outside the configured server" }
    val root = base.encodedPath.trimEnd('/')
    require(url.encodedPath == root || url.encodedPath.startsWith("$root/")) { "WebDAV href points outside the configured folder" }
    return url
}
