package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import java.io.IOException

/** Call off the main thread. Native artwork first, then bounded Ogg comments. */
object EmbeddedArtworkReader {
    /** Unlike read(), a failed read never looks like confirmed artwork absence. */
    fun readChecked(context: Context, uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        val embedded = try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } finally { retriever.release() }
        return readChecked(context, uri, embedded)
    }

    fun readChecked(context: Context, uri: Uri, embedded: ByteArray?): ByteArray? {
        if (embedded != null && embedded.isNotEmpty()) return embedded
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("Cannot open artwork source")
        return stream.buffered().use { input ->
            input.mark(4)
            val signature = ByteArray(4)
            var count = 0
            while (count < 4) {
                val next = input.read(signature, count, 4 - count)
                if (next < 0) break
                if (next > 0) count += next
            }
            input.reset()
            if (count < 4) throw IOException("Incomplete artwork source")
            if (!signature.contentEquals("OggS".toByteArray(Charsets.US_ASCII))) return@use null
            var absent = false
            val picture = OggArtworkReader.read(input, onConfirmedAbsent = { absent = true }) { Base64.decode(it, Base64.DEFAULT) }
            if (picture == null && !absent) throw IOException("Artwork comments could not be parsed")
            picture
        }
    }

    fun read(context: Context, uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        val embedded = try {
            retriever.setDataSource(context, uri)
            retriever.embeddedPicture
        } catch (_: Exception) { null } finally { retriever.release() }
        return read(context, uri, embedded)
    }

    fun read(context: Context, uri: Uri, embedded: ByteArray?): ByteArray? {
        if (embedded != null && embedded.isNotEmpty()) return embedded
        return runCatching {
            context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                OggArtworkReader.read(input) { Base64.decode(it, Base64.DEFAULT) }
            }
        }.getOrNull()
    }
}

