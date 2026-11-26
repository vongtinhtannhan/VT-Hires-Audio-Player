package hires.vppdangngoan.vthiresaudio.feature.player

/** One word (or syllable) of an Enhanced LRC line; [text] keeps its own spacing. */
data class LyricWord(val startMs: Long, val text: String)

/** [words] is set only for Enhanced LRC lines such as `[00:01.00]<00:01.00>Hel<00:01.30>lo <00:01.80>world`. */
data class LyricLine(val timeMs: Long?, val text: String, val words: List<LyricWord>? = null)

object LyricsParser {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
    /** Enhanced LRC per-word time tag. */
    internal val wordTag = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")

    private fun millis(match: MatchResult): Long {
        val fraction = match.groupValues.getOrNull(3).orEmpty().padEnd(3, '0').take(3).toLongOrNull() ?: 0L
        return match.groupValues[1].toLong() * 60_000 + match.groupValues[2].toLong() * 1_000 + fraction
    }

    /** LRC ID tags such as `[ar:Artist]`, `[ti:Title]`, `[offset:+300]`: metadata, never lyric text. */
    private val idTag = Regex("""^\s*\[([a-zA-Z#]+):([^\]]*)]\s*$""")

    /**
     * `[offset:n]` in milliseconds; by the LRC convention a positive value shows lyrics sooner,
     * so it is subtracted from every time stamp (0 when absent or malformed).
     */
    fun isIdTag(line: String): Boolean = idTag.matches(line)

    fun fileOffsetMs(source: String): Long = source.lineSequence()
        .mapNotNull { idTag.matchEntire(it) }
        .firstOrNull { it.groupValues[1].equals("offset", ignoreCase = true) }
        ?.groupValues?.get(2)?.trim()?.removePrefix("+")?.toLongOrNull() ?: 0L

    fun parse(source: String, offsetMs: Long = 0L): List<LyricLine> {
        val totalOffset = offsetMs - fileOffsetMs(source)
        return source.lineSequence().flatMap { raw ->
            if (idTag.matches(raw)) return@flatMap emptySequence()
            val stamps = timestamp.findAll(raw).toList()
            val body = raw.replace(timestamp, "")
            val words = wordsOf(body, totalOffset)
            val text = body.replace(wordTag, "").trim()
            when {
                text.isEmpty() -> emptySequence()
                stamps.isEmpty() && words != null -> sequenceOf(LyricLine(words.first().startMs, text, words))
                stamps.isEmpty() -> sequenceOf(LyricLine(null, text))
                else -> {
                    val first = millis(stamps.first())
                    stamps.asSequence().map { stamp ->
                        // A line repeated under several stamps sings its words at the same pace each time.
                        val shift = millis(stamp) - first
                        LyricLine((millis(stamp) + totalOffset).coerceAtLeast(0L), text,
                            words?.map { it.copy(startMs = (it.startMs + shift).coerceAtLeast(0L)) })
                    }
                }
            }
        }.sortedWith(compareBy(nullsLast()) { it.timeMs }).toList()
    }

    /** Splits [body] at its `<mm:ss.xx>` tags; null when the line has no timed words. */
    private fun wordsOf(body: String, offsetMs: Long): List<LyricWord>? {
        val tags = wordTag.findAll(body).toList()
        if (tags.isEmpty()) return null
        fun start(tag: MatchResult) = (millis(tag) + offsetMs).coerceAtLeast(0L)
        val words = mutableListOf<LyricWord>()
        // Text before the first tag is sung from the first tag's time.
        body.substring(0, tags.first().range.first).takeIf { it.isNotBlank() }?.let { words += LyricWord(start(tags.first()), it) }
        tags.forEachIndexed { index, tag ->
            val end = tags.getOrNull(index + 1)?.range?.first ?: body.length
            // A tag followed by nothing is an end-of-line marker, not a word.
            body.substring(tag.range.last + 1, end).takeIf { it.isNotEmpty() }?.let { words += LyricWord(start(tag), it) }
        }
        if (words.isEmpty()) return null
        words[0] = words[0].copy(text = words[0].text.trimStart())
        words[words.lastIndex] = words.last().copy(text = words.last().text.trimEnd())
        return words.filter { it.text.isNotEmpty() }.takeIf { it.isNotEmpty() }
    }

    fun currentLine(lines: List<LyricLine>, positionMs: Long): LyricLine? = lines
        .filter { (it.timeMs ?: Long.MAX_VALUE) <= positionMs }
        .maxByOrNull { it.timeMs ?: Long.MIN_VALUE }
}
