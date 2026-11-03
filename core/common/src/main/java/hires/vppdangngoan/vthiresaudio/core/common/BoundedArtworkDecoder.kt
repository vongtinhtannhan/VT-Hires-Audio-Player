package hires.vppdangngoan.vthiresaudio.core.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** CPU work: callers decode on a background dispatcher, then let the UI own the bitmap. */
object BoundedArtworkDecoder {
    const val MAX_UI_BYTES = 8 * 1024 * 1024

    fun decode(bytes: ByteArray?, maxEdge: Int): Bitmap? {
        if (bytes == null || bytes.isEmpty() || bytes.size > MAX_UI_BYTES || maxEdge <= 0) return null
        // Bound output even if a caller accidentally supplies an enormous edge.
        val edge = maxEdge.coerceAtMost(2048)
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while ((bounds.outWidth.toLong() + sample - 1) / sample > edge ||
                (bounds.outHeight.toLong() + sample - 1) / sample > edge) {
                if (sample > Int.MAX_VALUE / 2) return null
                sample *= 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            })
        } catch (_: RuntimeException) { null }
        catch (_: OutOfMemoryError) { null }
    }
}
