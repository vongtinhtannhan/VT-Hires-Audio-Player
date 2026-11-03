package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.ts.AdtsExtractor

@UnstableApi
internal class NavidromeExtractorsFactory : ExtractorsFactory {
    private val original = DefaultExtractorsFactory()
    private val aac128 = DefaultExtractorsFactory().setAdtsExtractorFlags(AdtsExtractor.FLAG_ENABLE_CONSTANT_BITRATE_SEEKING_ALWAYS)

    override fun createExtractors(): Array<Extractor> = original.createExtractors()

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        // Media3 1.8 passes the logical MediaItem URI here, even after the
        // DataSource resolved it. The recorded resolution also distinguishes cache.
        val requested = NavidromeStreamingSettings.isAac128Request(uri) ||
            (uri.scheme == "navidrome" && NavidromeStreamingSettings.aac128Requested(uri.toString()))
        val factory = if (requested) aac128 else original
        return factory.createExtractors(uri, responseHeaders)
    }
}
