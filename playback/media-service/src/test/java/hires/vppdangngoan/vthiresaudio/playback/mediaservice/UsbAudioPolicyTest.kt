package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbAudioPolicyTest {
    private val dac = UsbAudioStatus(
        connected = true,
        name = "Test DAC",
        sampleRates = intArrayOf(44_100, 48_000, 96_000),
        channelCounts = intArrayOf(2),
        encodings = intArrayOf(),
        enabled = true,
    )

    @Test
    fun compatibleStereoFormatDoesNotTriggerStrictPause() {
        val result = UsbAudioPolicy.validateFormat(dac, sampleRate = 96_000, channels = 2)

        assertFalse(result.incompatible)
        assertTrue(result.summary.startsWith("Format compatible"))
    }

    @Test
    fun unsupportedSampleRateTriggersStrictPause() {
        val result = UsbAudioPolicy.validateFormat(dac, sampleRate = 192_000, channels = 2)

        assertTrue(result.incompatible)
        assertTrue(result.summary.contains("resample"))
    }

    @Test
    fun missingDacCapabilityDoesNotTriggerStrictPause() {
        val unknownCapability = dac.copy(sampleRates = intArrayOf(), channelCounts = intArrayOf())

        val result = UsbAudioPolicy.validateFormat(unknownCapability, sampleRate = 96_000, channels = 2)

        assertFalse(result.incompatible)
        assertTrue(result.summary.contains("không công bố"))
    }

    @Test
    fun unsupportedChannelCountTriggersStrictPause() {
        val result = UsbAudioPolicy.validateFormat(dac, sampleRate = 48_000, channels = 6)

        assertTrue(result.incompatible)
        assertTrue(result.summary.contains("trộn kênh"))
    }

    @Test
    fun verifiedUsbRouteAndMatchingAudioTrackIsReportedWithoutBitPerfectClaim() {
        val result = UsbAudioPolicy.playbackVerification(
            status = dac,
            routeStatus = "Đang route USB DAC: Test DAC",
            renderedStatus = "AudioTrack: 96000 Hz · PCM 24-bit · đầu vào AudioTrack khớp sample rate nguồn",
        )

        assertEquals("USB DAC đã route · sample rate AudioTrack khớp nguồn", result.title)
        assertTrue(result.detail.contains("không cho ứng dụng xác nhận bit-perfect"))
    }

    @Test
    fun systemRouteIsReportedAsNotUsingUsbDac() {
        val result = UsbAudioPolicy.playbackVerification(
            status = dac,
            routeStatus = "Route hệ thống hiện tại: Pixel 6 Pro (không phải USB DAC)",
            renderedStatus = "AudioTrack: 48000 Hz · PCM 16-bit",
        )

        assertEquals("USB DAC chưa là đầu ra thực tế", result.title)
    }

    @Test
    fun disabledUsbDoesNotReuseStaleVerifiedRoute() {
        val result = UsbAudioPolicy.playbackVerification(
            status = dac.copy(enabled = false),
            routeStatus = "Đang route USB DAC: Test DAC",
            renderedStatus = "AudioTrack: 96000 Hz · PCM 24-bit · đầu vào AudioTrack khớp sample rate nguồn",
        )

        assertEquals("USB Hi-Fi đang tắt", result.title)
    }
}
