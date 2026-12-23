package hires.vppdangngoan.vthiresaudio.source.local

import android.os.Build
import android.provider.MediaStore
import hires.vppdangngoan.vthiresaudio.core.database.folderPathOf

/** Shorter files are message sounds and voice clips far more often than songs. */
internal const val MIN_MUSIC_MS = 30_000L

/** `app_preferences` switch, on by default: "Scan storage" leaves out ringtones, recordings and short files. */
const val SKIP_SHORT_SOUNDS_KEY = "skip_short_sounds"

/** IS_MUSIC is not used: some vendors leave it unset for real songs. */
internal fun notMusicColumns(sdk: Int = Build.VERSION.SDK_INT): List<String> = buildList {
    add(MediaStore.Audio.AudioColumns.IS_RINGTONE)
    add(MediaStore.Audio.AudioColumns.IS_NOTIFICATION)
    add(MediaStore.Audio.AudioColumns.IS_ALARM)
    add(MediaStore.Audio.AudioColumns.IS_PODCAST)
    if (sdk >= 31) add("is_recording")
}

/** An unknown length (null or 0) is not proof of a short file. */
internal fun isNotMusic(flagged: Boolean, durationMs: Long?): Boolean = flagged || (durationMs ?: 0L) in 1L until MIN_MUSIC_MS

/** The same relative path can exist on internal storage and on an SD card, so cards keep their volume name. */
internal fun mediaStoreFolderPath(volume: String?, relativePath: String): String =
    folderPathOf(if (volume.isNullOrBlank() || volume == "external_primary") relativePath else "$volume/$relativePath")
