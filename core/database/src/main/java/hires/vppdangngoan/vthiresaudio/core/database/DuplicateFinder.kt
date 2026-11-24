package hires.vppdangngoan.vthiresaudio.core.database

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText
import java.util.Locale

/** The few columns duplicate detection needs, so a 20,000 track library is cheap to load. */
data class DuplicateCandidate(
    val id: Long,
    val sourceId: Long,
    val uri: String,
    val title: String,
    val artistName: String?,
    val albumArtist: String?,
    val durationMs: Long?,
    val codec: String?,
    val bitrate: Int?,
    val sampleRate: Int?,
    val bitDepth: Int?,
    val fileSize: Long?,
    val qualityCategory: String,
)

/** [tracks] is ordered best first, so [best] is the copy to keep. */
data class DuplicateGroup(val title: String, val artist: String, val tracks: List<DuplicateCandidate>) {
    val best: DuplicateCandidate get() = tracks.first()
    val others: List<DuplicateCandidate> get() = tracks.drop(1)
}

/**
 * Finds songs that are the same recording stored more than once.
 *
 * Two tracks are duplicates when their normalized title and artist match and their durations differ
 * by at most [DURATION_TOLERANCE_MS]. Version words ("live", "remix", "acoustic", ...) stay part of
 * the title, so a live recording never matches the studio take. Tracks without an artist or a
 * duration are skipped: there is not enough evidence to call them duplicates. This only
 * reports; hiding or deleting is the caller's decision.
 */
object DuplicateFinder {
    const val DURATION_TOLERANCE_MS = 2_000L

    /** Case-folded, NFC, punctuation and spacing removed. Diacritics are kept: "Đặng" and "Dang" differ. */
    fun normalize(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val nfc = MetadataText.nfc(text).lowercase(Locale.ROOT)
        val out = StringBuilder(nfc.length)
        var pendingSpace = false
        for (char in nfc) {
            val keep = Character.isLetterOrDigit(char) ||
                Character.getType(char) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(char) == Character.COMBINING_SPACING_MARK.toInt()
            if (keep) {
                if (pendingSpace && out.isNotEmpty()) out.append(' ')
                pendingSpace = false
                out.append(char)
            } else pendingSpace = true
        }
        return out.toString()
    }

    fun find(candidates: List<DuplicateCandidate>): List<DuplicateGroup> {
        val keyed = candidates.mapNotNull { candidate ->
            val duration = candidate.durationMs?.takeIf { it > 0 } ?: return@mapNotNull null
            val title = normalize(candidate.title)
            val artist = normalize(candidate.artistName ?: candidate.albumArtist)
            if (title.isEmpty() || artist.isEmpty()) null else Triple(title to artist, duration, candidate)
        }
        val groups = mutableListOf<DuplicateGroup>()
        for ((key, members) in keyed.groupBy { it.first }) {
            if (members.size < 2) continue
            // Chain by duration so one outlier does not merge two different versions.
            var cluster = mutableListOf<Triple<Pair<String, String>, Long, DuplicateCandidate>>()
            fun flush() {
                if (cluster.size >= 2) {
                    val ordered = cluster.map { it.third }.sortedWith(BEST_FIRST)
                    groups += DuplicateGroup(ordered.first().title, ordered.first().artistName ?: ordered.first().albumArtist.orEmpty(), ordered)
                }
                cluster = mutableListOf()
            }
            for (member in members.sortedBy { it.second }) {
                if (cluster.isNotEmpty() && member.second - cluster.last().second > DURATION_TOLERANCE_MS) flush()
                cluster += member
            }
            flush()
        }
        return groups.sortedWith(compareBy({ normalize(it.artist) }, { normalize(it.title) }, { it.best.id }))
    }

    private fun qualityRank(category: String) = when (category.lowercase(Locale.ROOT)) {
        "hires" -> 3
        "lossless" -> 2
        "lossy" -> 1
        else -> 0
    }

    /** Higher category, bit depth, sample rate, bitrate, then size win; the id keeps ties stable. */
    internal val BEST_FIRST: Comparator<DuplicateCandidate> = Comparator { a, b ->
        compareValuesBy(b, a,
            { qualityRank(it.qualityCategory) }, { it.bitDepth ?: 0 }, { it.sampleRate ?: 0 },
            { it.bitrate ?: 0 }, { it.fileSize ?: 0L },
        ).let { if (it != 0) it else a.id.compareTo(b.id) }
    }
}
