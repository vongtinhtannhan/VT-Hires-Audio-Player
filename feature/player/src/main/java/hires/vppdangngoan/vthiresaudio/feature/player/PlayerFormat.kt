package hires.vppdangngoan.vthiresaudio.feature.player



/** Now Playing badge for the library's quality category, or null when the quality is not known. */
internal fun nowPlayingQuality(category: String?, aac128: Boolean): String? = when {
    aac128 -> "AAC 128K"
    category == "Hires" -> "HI-RES"
    category == "Lossless" -> "LOSSLESS"
    category == "Lossy" -> "LOSSY"
    else -> null
}

internal fun formatBytes(bytes: Long?): String = when { bytes == null -> "—"; bytes >= 1_000_000_000 -> "%.1f GB".format(bytes / 1_000_000_000.0); bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000.0); else -> "%.0f KB".format(bytes / 1_000.0) }

internal fun formatLabel(codec: String?): String = codec.orEmpty().substringAfterLast('/').substringAfterLast('.').uppercase().ifBlank { "—" }

internal fun shortSampleRate(rate: Int?): String = when {
    rate == null || rate <= 0 -> "—"
    rate % 1000 == 0 -> "${rate / 1000}kHz"
    rate >= 1000 -> "%.1f".format(rate / 1000.0).removeSuffix(".0") + "kHz"
    else -> "${rate}Hz"
}

internal fun formatTime(milliseconds: Long): String {
    val totalSeconds = (milliseconds / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
