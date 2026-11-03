package hires.vppdangngoan.vthiresaudio.feature.player

data class LyricLine(val timeMs: Long?, val text: String)

object LyricsParser {
    private val timestamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]" )

    fun parse(source: String, offsetMs: Long = 0L): List<LyricLine> = source.lineSequence().flatMap { line ->
        val text = line.replace(timestamp, "").trim()
        val matches = timestamp.findAll(line).toList()
        if (matches.isEmpty()) sequenceOf(LyricLine(null, text)) else matches.asSequence().map { match ->
            val minutes = match.groupValues[1].toLong()
            val seconds = match.groupValues[2].toLong()
            val fraction = match.groupValues.getOrNull(3).orEmpty().padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            LyricLine((minutes * 60_000 + seconds * 1_000 + fraction + offsetMs).coerceAtLeast(0L), text)
        }
    }.filter { it.text.isNotEmpty() }.sortedWith(compareBy(nullsLast()) { it.timeMs }).toList()

    fun currentLine(lines: List<LyricLine>, positionMs: Long): LyricLine? = lines
        .filter { (it.timeMs ?: Long.MAX_VALUE) <= positionMs }
        .maxByOrNull { it.timeMs ?: Long.MIN_VALUE }
}
