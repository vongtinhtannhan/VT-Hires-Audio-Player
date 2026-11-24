package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerPresetsTest {
    @Test fun everyPresetHasTenBandsInRange() {
        listOf("flat", "bass", "vocal", "treble").forEach { name ->
            val gains = EqualizerPresets.gainsFor(name, null)
            assertEquals(name, 10, gains.size)
            assertTrue(name, gains.all { it in EqualizerPresets.MIN_GAIN_DB..EqualizerPresets.MAX_GAIN_DB })
        }
        assertTrue(EqualizerPresets.gainsFor("flat", null).all { it == 0f })
    }

    @Test fun customReadsTheStoredGains() {
        assertEquals(listOf(1f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f), EqualizerPresets.gainsFor("custom", "1,2,3,4,5,6,7,8,9,10"))
    }

    @Test fun badStoredGainsFallBackToFlatInsteadOfCrashing() {
        val flat = List(10) { 0f }
        assertEquals(flat, EqualizerPresets.gainsFor("custom", null))
        assertEquals(flat, EqualizerPresets.gainsFor("custom", "1,2,3"))
        assertEquals(flat, EqualizerPresets.gainsFor("custom", "1,2,3,4,5,6,7,8,9,x"))
        assertEquals(flat, EqualizerPresets.gainsFor("custom", "1,2,3,4,5,6,7,8,9,NaN"))
        assertEquals(flat, EqualizerPresets.gainsFor("nonsense", ""))
    }

    @Test fun storedGainsAreClampedToTheSliderRange() {
        val gains = EqualizerPresets.parse("99,-99,0,0,0,0,0,0,0,0")
        assertEquals(12f, gains[0], 0f)
        assertEquals(-12f, gains[1], 0f)
    }

    @Test fun serializeRoundTripsAndIsAcceptedByTheBackupValidator() {
        val gains = listOf(-12f, -3f, 0f, 1f, 2.5f, 4f, 5f, 6f, 11f, 12f)
        val text = EqualizerPresets.serialize(gains)
        assertEquals("-12,-3,0,1,2.5,4,5,6,11,12", text)
        assertEquals(gains, EqualizerPresets.parse(text))
        assertTrue(text.matches(Regex("-?\\d+(\\.\\d+)?(,-?\\d+(\\.\\d+)?){9}")))
    }

    @Test fun settingsMapGainsOntoTheTenFixedFrequencies() {
        val settings = EqualizerPresets.settings(true, EqualizerPresets.gainsFor("bass", null))
        assertTrue(settings.enabled)
        assertEquals(EqualizerPresets.FREQUENCIES.toList(), settings.bands.map { it.frequencyHz })
        assertEquals(6f, settings.bands.first().gainDb, 0f)
        // Headroom equals the largest boost.
        assertEquals(-6f, settings.preampDb, 0f)
        assertFalse(EqualizerPresets.settings(false, List(10) { 0f }).enabled)
    }
}
