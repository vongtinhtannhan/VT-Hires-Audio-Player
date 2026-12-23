package hires.vppdangngoan.vthiresaudio.core.model

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.Charset
import java.text.Normalizer

/** Display text only. Never apply this to resource paths or URIs. */
object MetadataText {
    const val VERSION = 2
    private val suspicious = Regex("[ÃÂÄÆá][\\u0080-\\u00BF]|[ÃÂÄÆ][^\\p{ASCII}]")
    fun nfc(value: String): String = Normalizer.normalize(value.removePrefix("\uFEFF"), Normalizer.Form.NFC)

    /**
     * Key for sorting and searching: lower case, diacritics removed ("Ánh" -> "anh"), "đ" -> "d",
     * whitespace collapsed. SQLite's NOCASE only folds ASCII, so this is stored in a column.
     * Never use it for display or for paths.
     */
    fun sortKey(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(value.removePrefix("\uFEFF"), Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        var pendingSpace = false
        for (char in decomposed) {
            when {
                Character.getType(char) == Character.NON_SPACING_MARK.toInt() -> Unit
                char.isWhitespace() -> pendingSpace = out.isNotEmpty()
                else -> {
                    if (pendingSpace) out.append(' ')
                    pendingSpace = false
                    out.append(if (char == 'đ' || char == 'Đ') 'd' else char.lowercaseChar())
                }
            }
        }
        return out.toString()
    }

    fun clean(value: String): String {
        var current = value
        // Only repair reversible UTF-8 mojibake with an actual suspicious sequence.
        repeat(2) {
            if (!suspicious.containsMatchIn(current)) return@repeat
            val before = current
            val candidates = listOf("ISO-8859-1", "windows-1252").mapNotNull { name ->
                runCatching {
                    val charset = Charset.forName(name)
                    val bytes = charset.newEncoder().onUnmappableCharacter(CodingErrorAction.REPORT)
                        .onMalformedInput(CodingErrorAction.REPORT).encode(java.nio.CharBuffer.wrap(before))
                    val decoded = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(bytes).toString()
                    decoded.takeIf { it != before && it.none { c -> c == '\uFFFD' || (c.isISOControl() && c !in "\n\r\t") } }
                }.getOrNull()
            }
            candidates.firstOrNull()?.let { current = it }
        }
        return nfc(current)
    }

    fun decodeText(bytes: ByteArray): String {
        val (offset, charset) = when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> 3 to Charsets.UTF_8
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> 2 to Charsets.UTF_16LE
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> 2 to Charsets.UTF_16BE
            else -> 0 to Charsets.UTF_8
        }
        return nfc(charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString())
    }
}
