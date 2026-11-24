package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.EqBand
import hires.vppdangngoan.vthiresaudio.playback.nativeaudio.EqSettings

/**
 * The 10-band graphic equalizer's presets and stored form. Gains live in `player_prefs`:
 * `equalizer_preset` (flat, bass, vocal, treble, custom) and `equalizer_gains`, ten comma-separated dB
 * values used when the preset is `custom`.
 */
object EqualizerPresets {
    const val KEY_ENABLED = "equalizer_enabled"
    const val KEY_PRESET = "equalizer_preset"
    const val KEY_GAINS = "equalizer_gains"
    const val CUSTOM = "custom"
    const val MIN_GAIN_DB = -12f
    const val MAX_GAIN_DB = 12f

    val FREQUENCIES = floatArrayOf(31f, 62f, 125f, 250f, 500f, 1_000f, 2_000f, 4_000f, 8_000f, 16_000f)
    val LABELS = listOf("31 Hz", "62 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")
    val BAND_COUNT get() = FREQUENCIES.size

    private val PRESETS = mapOf(
        "flat" to List(10) { 0f },
        "bass" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
        "vocal" to listOf(-2f, -1f, 0f, 1f, 3f, 4f, 3f, 1f, 0f, -1f),
        "treble" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 2f, 4f, 5f, 6f),
    )

    fun isPreset(name: String?) = name in PRESETS

    /** Ten gains for [preset]; `custom` (or anything unknown) reads [stored]. Always 10 values in -12..12. */
    fun gainsFor(preset: String?, stored: String?): List<Float> =
        PRESETS[preset?.lowercase()] ?: parse(stored)

    fun parse(text: String?): List<Float> {
        val values = text?.split(',')?.map { it.trim().toFloatOrNull() }.orEmpty()
        if (values.size != BAND_COUNT || values.any { it == null || !it.isFinite() }) return List(BAND_COUNT) { 0f }
        return values.map { it!!.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB) }
    }

    fun serialize(gains: List<Float>): String =
        gains.take(BAND_COUNT).joinToString(",") { it.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB).let { g -> if (g % 1f == 0f) g.toInt().toString() else g.toString() } }

    fun settings(enabled: Boolean, gains: List<Float>) = EqSettings(
        enabled,
        FREQUENCIES.mapIndexed { index, frequency -> EqBand(frequency, gains.getOrElse(index) { 0f }) },
    )
}
