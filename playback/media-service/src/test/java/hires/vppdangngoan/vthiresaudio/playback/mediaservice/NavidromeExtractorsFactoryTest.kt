package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.extractor.*
import androidx.media3.extractor.ts.AdtsExtractor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class NavidromeExtractorsFactoryTest {
    private fun seekable(uri: String): Boolean {
        // Valid ADTS framing is sufficient to exercise extraction/seek-map logic;
        // no audio decoder or NAS is involved in this test.
        val frame = byteArrayOf(0xff.toByte(), 0xf1.toByte(), 0x50, 0x80.toByte(), 0x01, 0x7f, 0xfc.toByte(), 0, 0, 0, 0)
        val bytes = ByteArray(frame.size * 300) { frame[it % frame.size] }.inputStream()
        val input = DefaultExtractorInput(DataReader { buffer, offset, length -> bytes.read(buffer, offset, length) }, 0L, C.LENGTH_UNSET.toLong())
        val extractor = NavidromeExtractorsFactory().createExtractors(Uri.parse(uri), emptyMap()).filterIsInstance<AdtsExtractor>().single()
        var map: SeekMap? = null
        extractor.init(object : ExtractorOutput {
            override fun track(id: Int, type: Int): TrackOutput = DummyTrackOutput()
            override fun endTracks() {}
            override fun seekMap(seekMap: SeekMap) { map = seekMap }
        })
        try {
            val position = PositionHolder()
            while (extractor.read(input, position) != Extractor.RESULT_END_OF_INPUT) { }
            return requireNotNull(map).isSeekable
        } finally { extractor.release() }
    }

    @Test fun estimatesSeekOnlyForNavidromeAac128Requests() {
        assertTrue(seekable("https://nas/rest/stream.view?format=aac&maxBitRate=128"))
        assertFalse(seekable("https://nas/rest/stream.view?format=raw"))
        assertFalse(seekable("file:///music/original.aac"))
        assertFalse(seekable("content://media/audio/1"))
    }

    @Test fun logicalMediaUriUsesResolvedQualityAndKeepsCachedOriginalUnchanged() {
        val logical = "navidrome://account/seek-test"
        try {
            NavidromeStreamingSettings.recordResolution(logical, "https://nas/rest/stream.view?format=aac&maxBitRate=128")
            assertTrue(seekable(logical))
            NavidromeStreamingSettings.recordResolution(logical, "file:///cache/original.aac")
            assertFalse(seekable(logical))
            NavidromeStreamingSettings.recordResolution(logical, "https://nas/rest/stream.view?format=raw")
            assertFalse(seekable(logical))
        } finally { NavidromeStreamingSettings.clearResolution(logical) }
    }
}
