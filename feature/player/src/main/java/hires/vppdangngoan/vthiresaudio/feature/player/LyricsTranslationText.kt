package hires.vppdangngoan.vthiresaudio.feature.player

private val lyricTimestamp = Regex("^(\\s*(?:\\[\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?\\])+)(.*)$")
private val lyricMetadata = Regex("^\\s*\\[(?:ar|al|ti|au|by|offset|re|ve|length):.*]\\s*$", RegexOption.IGNORE_CASE)

internal suspend fun translateLyricsText(text: String, translate: suspend (String) -> String): String {
    val cache = mutableMapOf<String, String>()
    val output = mutableListOf<String>()
    for (line in text.lines()) {
        output += if (line.isBlank() || lyricMetadata.matches(line)) line else {
            val match = lyricTimestamp.find(line)
            val content = (match?.groupValues?.get(2) ?: line).replace(LyricsParser.wordTag, "").trim()
            if (content.isBlank()) line else {
                val translated = cache[content] ?: translate(content).also { cache[content] = it }
                (match?.groupValues?.get(1) ?: "") + translated
            }
        }
    }
    return output.joinToString("\n")
}
