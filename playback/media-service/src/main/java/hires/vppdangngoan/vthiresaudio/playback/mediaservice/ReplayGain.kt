package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import androidx.media3.common.C
import androidx.media3.common.Metadata
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlin.math.pow

enum class ReplayGainMode(val key: String) {
    OFF("off"), TRACK("track"), ALBUM("album");

    companion object {
        fun from(key: String?): ReplayGainMode = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/** Preference keys; kept outside the @UnstableApi [ReplayGain] object so settings UI can use them without opting in. */
object ReplayGainSettings {
    const val KEY_MODE = "replaygain_mode"
    /** Gain in dB (0, -3, -6, ...) for tracks that carry no ReplayGain tag. */
    const val KEY_UNTAGGED_DB = "replaygain_untagged_db"
}

/** Gains are in dB relative to the ReplayGain 2.0 reference (-18 LUFS). Peaks are linear (1.0 = full scale). */
data class ReplayGainTags(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null,
) {
    val isEmpty get() = trackGainDb == null && albumGainDb == null
}

/**
 * ReplayGain read from the tags Media3's extractors already parse (ID3 TXXX, Vorbis comments of
 * FLAC/Ogg/Opus, MP4 `----` freeform atoms), so it works for local, SMB, WebDAV and Navidrome
 * sources without a database column.
 *
 * Gain is applied through `Player.volume`, which can only attenuate. Positive gains are therefore
 * limited to 0 dB: loud masters are brought down to the reference level, quiet tracks are left
 * as they are. That also means the result can never clip, so peaks are not needed to limit it.
 * The bit-perfect sink treats any volume other than 1.0 as a violation, so callers must not
 * apply gain while USB Hi-Fi is enabled.
 */
@UnstableApi
object ReplayGain {
    const val KEY_MODE = ReplayGainSettings.KEY_MODE
    const val KEY_UNTAGGED_DB = ReplayGainSettings.KEY_UNTAGGED_DB
    const val MIN_VOLUME = 0.03f
    private const val R128_TO_REPLAYGAIN_DB = 5f // R128 reference is -23 LUFS, ReplayGain 2.0 is -18 LUFS.

    private val gainPattern = Regex("^\\s*([+-]?\\d+(?:[.,]\\d+)?)\\s*(?:dB)?\\s*$", RegexOption.IGNORE_CASE)

    /** "-6.54 dB", "+3,2dB" or "-6.54"; null for anything else or an implausible value. */
    fun parseGainDb(text: String?): Float? {
        val value = gainPattern.matchEntire(text ?: return null)?.groupValues?.get(1)?.replace(',', '.')?.toFloatOrNull()
        return value?.takeIf { it.isFinite() && it in -60f..60f }
    }

    fun parsePeak(text: String?): Float? =
        text?.trim()?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }

    /** Opus `R128_*_GAIN` is an integer in 1/256 dB relative to -23 LUFS. */
    fun parseR128GainDb(text: String?): Float? {
        val q78 = text?.trim()?.toIntOrNull() ?: return null
        return (q78 / 256f + R128_TO_REPLAYGAIN_DB).takeIf { it in -60f..60f }
    }

    fun dbToVolume(db: Float): Float = 10f.pow(db / 20f).coerceIn(MIN_VOLUME, 1f)

    /** Player volume for [tags]; 1.0 when [mode] is off. Album mode falls back to the track gain and vice versa. */
    fun volumeFor(mode: ReplayGainMode, tags: ReplayGainTags, untaggedDb: Int): Float {
        if (mode == ReplayGainMode.OFF) return 1f
        val gain = when (mode) {
            ReplayGainMode.ALBUM -> tags.albumGainDb ?: tags.trackGainDb
            else -> tags.trackGainDb ?: tags.albumGainDb
        }
        return dbToVolume(gain ?: untaggedDb.coerceIn(-24, 0).toFloat())
    }

    fun tagsFrom(tracks: Tracks): ReplayGainTags {
        var result = ReplayGainTags()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_AUDIO) continue
            for (index in 0 until group.length) {
                if (group.isTrackSelected(index)) result = merge(result, tagsFrom(group.getTrackFormat(index).metadata))
            }
        }
        return result
    }

    fun tagsFrom(metadata: Metadata?): ReplayGainTags {
        var tags = ReplayGainTags()
        if (metadata == null) return tags
        for (index in 0 until metadata.length()) {
            when (val entry = metadata[index]) {
                is TextInformationFrame ->
                    if (entry.id == "TXXX") tags = tags.with(entry.description, entry.values.firstOrNull())
                is VorbisComment -> tags = tags.with(entry.key, entry.value)
                is InternalFrame -> tags = tags.with(entry.description, entry.text)
            }
        }
        return tags
    }

    private fun merge(a: ReplayGainTags, b: ReplayGainTags) = ReplayGainTags(
        a.trackGainDb ?: b.trackGainDb, a.albumGainDb ?: b.albumGainDb, a.trackPeak ?: b.trackPeak, a.albumPeak ?: b.albumPeak,
    )

    private fun ReplayGainTags.with(name: String?, value: String?): ReplayGainTags = when (name?.trim()?.uppercase()) {
        "REPLAYGAIN_TRACK_GAIN" -> copy(trackGainDb = parseGainDb(value) ?: trackGainDb)
        "REPLAYGAIN_ALBUM_GAIN" -> copy(albumGainDb = parseGainDb(value) ?: albumGainDb)
        "REPLAYGAIN_TRACK_PEAK" -> copy(trackPeak = parsePeak(value) ?: trackPeak)
        "REPLAYGAIN_ALBUM_PEAK" -> copy(albumPeak = parsePeak(value) ?: albumPeak)
        // An explicit ReplayGain tag wins over the Opus R128 equivalent.
        "R128_TRACK_GAIN" -> copy(trackGainDb = trackGainDb ?: parseR128GainDb(value))
        "R128_ALBUM_GAIN" -> copy(albumGainDb = albumGainDb ?: parseR128GainDb(value))
        else -> this
    }
}
