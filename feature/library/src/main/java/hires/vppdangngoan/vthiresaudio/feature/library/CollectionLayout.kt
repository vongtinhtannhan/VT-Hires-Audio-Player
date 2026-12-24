package hires.vppdangngoan.vthiresaudio.feature.library

import hires.vppdangngoan.vthiresaudio.core.model.Track

/**
 * Where each disc of an album begins: row index to disc number. Empty for a single disc, which
 * needs no headings. Songs without a disc number count as disc 1, where the list puts them.
 */
fun discStarts(tracks: List<Track>): Map<Int, Int> {
    val discs = tracks.map { it.discNumber ?: 1 }
    if (discs.distinct().size < 2) return emptyMap()
    return discs.indices.filter { it == 0 || discs[it] != discs[it - 1] }.associateWith { discs[it] }
}

/** "1 giờ 5 phút", rounded to the minute; null when no song has a known length. */
fun totalDuration(tracks: List<Track>, vi: Boolean): String? {
    val total = tracks.sumOf { it.durationMs ?: 0L }
    if (total <= 0) return null
    val minutes = ((total + 30_000) / 60_000).coerceAtLeast(1)
    val hours = minutes / 60
    return when {
        hours == 0L -> if (vi) "$minutes phút" else "$minutes min"
        minutes % 60 == 0L -> if (vi) "$hours giờ" else "$hours hr"
        else -> if (vi) "$hours giờ ${minutes % 60} phút" else "$hours hr ${minutes % 60} min"
    }
}

/** Adds [id] at the end, or takes it out: the order of taps is the order songs are added in. */
fun List<Long>.toggled(id: Long): List<Long> = if (id in this) this - id else this + id
