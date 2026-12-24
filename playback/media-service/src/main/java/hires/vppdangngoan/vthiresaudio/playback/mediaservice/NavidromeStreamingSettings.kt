package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import hires.vppdangngoan.vthiresaudio.source.navidrome.NavidromeStreamQuality

/** Streaming policy is separate from original-quality offline downloads. */
object NavidromeStreamingSettings {
    const val KEY_DATA_SAVER = "navidrome_aac_128_enabled"

    fun selectQuality(enabled: Boolean, hiFiEnabled: Boolean, strictEnabled: Boolean): NavidromeStreamQuality =
        if (enabled && !(hiFiEnabled && strictEnabled)) NavidromeStreamQuality.AAC_128 else NavidromeStreamQuality.ORIGINAL

    fun quality(context: Context): NavidromeStreamQuality {
        val prefs = context.getSharedPreferences(UsbAudioPolicy.PREFS, Context.MODE_PRIVATE)
        return selectQuality(prefs.getBoolean(KEY_DATA_SAVER, false), prefs.getBoolean(UsbAudioPolicy.KEY_HIFI, false),
            prefs.getBoolean(UsbAudioPolicy.KEY_STRICT, false))
    }

    private data class Resolution(val cached: Boolean, val quality: NavidromeStreamQuality)
    private val resolutions = linkedMapOf<String, Resolution>()

    internal fun isAac128Request(uri: Uri): Boolean = uri.scheme in listOf("http", "https") &&
        uri.lastPathSegment in listOf("stream.view", "stream") &&
        uri.getQueryParameter("format") == "aac" && uri.getQueryParameter("maxBitRate") == "128"

    @Synchronized
    fun recordResolution(logical: String, resolved: String) {
        if (!logical.startsWith("navidrome://")) return
        val uri = Uri.parse(resolved)
        val aac = isAac128Request(uri)
        resolutions.remove(logical)
        resolutions[logical] = Resolution(uri.scheme == "file", if (aac) NavidromeStreamQuality.AAC_128 else NavidromeStreamQuality.ORIGINAL)
        while (resolutions.size > 16) resolutions.remove(resolutions.keys.first())
    }

    @Synchronized
    fun clearResolution(uri: String?) { resolutions.remove(uri) }

    @Synchronized
    fun aac128Requested(uri: String?): Boolean = resolutions[uri]?.let { !it.cached && it.quality == NavidromeStreamQuality.AAC_128 } == true

    @Synchronized
    fun transportLabel(type: String?, uri: String?, buffering: Boolean, vi: Boolean = true): String {
        if (buffering) return if (vi) "Đang tải dữ liệu" else "Buffering"
        val resolved = resolutions[uri]
        if (uri.orEmpty().startsWith("navidrome://") && resolved != null) return when {
            resolved.cached -> if (vi) "Phát từ cache · không dùng dữ liệu nhạc mạng" else "From cache · no streaming data used"
            resolved.quality == NavidromeStreamQuality.AAC_128 -> if (vi) "Trực tuyến · yêu cầu AAC 128 kbps" else "Streaming · AAC 128 kbps requested"
            else -> if (vi) "Trực tuyến · chất lượng gốc" else "Streaming · original quality"
        }
        return PlaybackPresentation.transportLabel(type, uri, buffering, vi)
    }
}
