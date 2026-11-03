package hires.vppdangngoan.vthiresaudio.core.common

import hires.vppdangngoan.vthiresaudio.core.model.MetadataText
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

object BoundedLyricsReader {
    const val MAX_BYTES = 4 * 1024 * 1024
    const val MAX_CHARS = 1_000_000

    suspend fun read(input: InputStream): String = input.use {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = it.read(buffer, 0, minOf(buffer.size, MAX_BYTES + 1 - output.size()))
            if (count < 0) break
            if (count == 0) continue
            if (output.size() + count > MAX_BYTES) throw IOException("LRC exceeds 4 MiB")
            output.write(buffer, 0, count)
        }
        MetadataText.decodeText(output.toByteArray()).also { text ->
            if (text.length > MAX_CHARS) throw IOException("LRC exceeds one million characters")
        }
    }
}
