package hires.vppdangngoan.vthiresaudio.core.model

import java.util.Locale

/** Formats Media3 can extract and Android can decode without extra decoders. */
val PLAYABLE_AUDIO_EXTENSIONS = setOf("flac", "wav", "m4a", "alac", "mp3", "aac", "ogg", "opus", "mka", "mp4")

/** Container extensions hide the codec: ALAC normally lives in an .m4a file. */
fun audioCodecLabel(extension: String, mimeType: String?): String = when (mimeType?.lowercase(Locale.ROOT)) {
    "audio/alac" -> "ALAC"
    "audio/flac" -> "FLAC"
    else -> extension.uppercase(Locale.ROOT)
}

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
