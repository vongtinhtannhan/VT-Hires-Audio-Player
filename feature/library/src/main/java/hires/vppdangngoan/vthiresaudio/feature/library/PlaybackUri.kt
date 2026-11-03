package hires.vppdangngoan.vthiresaudio.feature.library

import android.content.Context
import android.net.Uri
import hires.vppdangngoan.vthiresaudio.playback.mediaservice.resolvePlaybackUri

suspend fun playbackUri(context: Context, uri: String): String = resolvePlaybackUri(context, uri)

/** Verifies local content before Media3 touches vendor ContentProviders. */
fun isReadablePlaybackUri(context: Context, uri: String): Boolean {
    if (!uri.startsWith("content://")) return true
    return runCatching {
        context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { descriptor ->
            descriptor.fileDescriptor.valid()
        } == true
    }.getOrDefault(false)
}
