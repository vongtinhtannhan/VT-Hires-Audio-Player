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

    fun parse(source: String, offsetMs: Long = 0L): List<LyricLine> = source.lineSequence().flatMap { raw ->
        val stamps = timestamp.findAll(raw).toList()
        val body = raw.replace(timestamp, "")
        val words = wordsOf(body, offsetMs)
        val text = body.replace(wordTag, "").trim()
        when {
            text.isEmpty() -> emptySequence()
            stamps.isEmpty() && words != null -> sequenceOf(LyricLine(words.first().startMs, text, words))
            stamps.isEmpty() -> sequenceOf(LyricLine(null, text))
            else -> stamps.asSequence().map { LyricLine((millis(it) + offsetMs).coerceAtLeast(0L), text, words) }
        }
    }.sortedWith(compareBy(nullsLast()) { it.timeMs }).toList()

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
