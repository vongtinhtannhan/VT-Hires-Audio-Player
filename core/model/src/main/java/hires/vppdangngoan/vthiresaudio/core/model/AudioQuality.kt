package hires.vppdangngoan.vthiresaudio.core.model

import java.util.Locale

/** A bitrate alone does not establish the sample resolution of lossless audio. */
fun audioQuality(codec: String?, bitDepth: Int?, sampleRate: Int?): String {
    val lossless = codec?.lowercase(Locale.ROOT) in setOf("flac", "alac", "wav", "ape", "aiff", "aif")
    return when {
        lossless && ((bitDepth ?: 0) > 16 || (sampleRate ?: 0) > 48_000) -> "Hires"
        lossless -> "Lossless"
        codec.isNullOrBlank() -> "Unknown"
        else -> "Lossy"
    }
}
