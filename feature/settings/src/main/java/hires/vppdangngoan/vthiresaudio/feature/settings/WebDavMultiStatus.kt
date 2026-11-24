package hires.vppdangngoan.vthiresaudio.feature.settings

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.PushbackReader
import java.io.Reader
import java.util.Locale

/** One `<response>` of a WebDAV multistatus body. [href] is exactly as the server sent it. */
internal data class DavResponse(val href: String, val isCollection: Boolean, val size: Long, val modified: String?)

/**
 * Reads a PROPFIND multistatus body with a real XML parser: entities, CDATA and any namespace
 * prefix are handled, and the body is never held as one string.
 */
internal fun parseMultiStatus(reader: Reader): List<DavResponse> {
    val input = PushbackReader(reader, 1)
    // Some servers put whitespace before the XML declaration, which strict parsers reject.
    while (true) {
        val next = input.read()
        if (next < 0) break
        if (!next.toChar().isWhitespace()) { input.unread(next); break }
    }
    val parser = android.util.Xml.newPullParser()
    val responses = ArrayList<DavResponse>()
    try {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(input)
        var inResponse = false
        var href: String? = null
        var collection = false
        var size = 0L
        var modified: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name.lowercase(Locale.ROOT)) {
                    "response" -> { inResponse = true; href = null; collection = false; size = 0L; modified = null }
                    "href" -> if (inResponse && href == null) href = parser.nextText().trim()
                    "collection" -> if (inResponse) collection = true
                    "getcontentlength" -> if (inResponse) size = parser.nextText().trim().toLongOrNull() ?: 0L
                    "getlastmodified" -> if (inResponse) modified = parser.nextText().trim()
                }
                XmlPullParser.END_TAG -> if (inResponse && parser.name.equals("response", ignoreCase = true)) {
                    href?.takeIf { it.isNotEmpty() }?.let { responses += DavResponse(it, collection, size, modified) }
                    inResponse = false
                }
            }
            event = parser.next()
        }
    } catch (error: XmlPullParserException) {
        throw IllegalStateException("WebDAV không trả về danh sách multistatus hợp lệ", error)
    }
    return responses
}
