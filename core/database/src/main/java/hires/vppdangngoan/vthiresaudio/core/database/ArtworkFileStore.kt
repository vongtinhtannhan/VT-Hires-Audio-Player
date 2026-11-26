package hires.vppdangngoan.vthiresaudio.core.database

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

object ArtworkFileStore {
    private const val THUMBNAIL_MAX_EDGE = 1024
    private const val MAX_DISPLAY_ARTWORK_BYTES = 8L * 1024 * 1024
    const val MAX_IMPORT_BYTES = 32 * 1024 * 1024
    const val MAX_IMPORT_PIXELS = 64_000_000L
    private const val PRUNE_GRACE_MS = 24 * 60 * 60 * 1000L
    private const val TOUCH_INTERVAL_MS = 60 * 60 * 1000L

    @Synchronized
    fun diskBytes(context: Context): Long = File(context.filesDir, "artwork").listFiles()
        ?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    @Synchronized
    fun clearFiles(context: Context) {
        ArtworkModels.clear()
        val directory = File(context.filesDir, "artwork").canonicalFile
        require(directory.parentFile == context.filesDir.canonicalFile)
        directory.listFiles()?.forEach { file ->
            require(file.canonicalFile.parentFile == directory)
            check(file.delete()) { "Cannot delete artwork file: ${file.name}" }
        }
    }

    /** Call on IO. Provider sizes are untrusted; enforce the bound while streaming. */
    fun readImport(context: Context, uri: Uri): ByteArray {
        val bytes = context.contentResolver.openInputStream(uri)?.use(::readBoundedImport)
            ?: throw IllegalArgumentException("Không thể đọc ảnh đã chọn")
        validateImport(bytes)
        return bytes
    }

    internal fun readBoundedImport(input: InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size, MAX_IMPORT_BYTES - output.size() + 1))
            if (count < 0) break
            if (count == 0) continue
            require(output.size().toLong() + count <= MAX_IMPORT_BYTES) { "Ảnh quá lớn, vui lòng chọn ảnh không quá 32 MB" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    internal fun validateImport(bytes: ByteArray) {
        require(bytes.size <= MAX_IMPORT_BYTES) { "Ảnh quá lớn, vui lòng chọn ảnh không quá 32 MB" }
        val bounds = imageBounds(bytes)
        validateImportDimensions(bounds.outWidth, bounds.outHeight)
    }

    internal fun validateImportDimensions(width: Int, height: Int) {
        require(width > 0 && height > 0) { "Ảnh không hợp lệ hoặc định dạng không được hỗ trợ" }
        require(width.toLong() * height <= MAX_IMPORT_PIXELS) {
            "Ảnh có độ phân giải quá lớn, vui lòng chọn ảnh không quá 64 triệu điểm ảnh"
        }
    }

    private fun imageBounds(bytes: ByteArray): BitmapFactory.Options = BitmapFactory.Options().apply {
        inJustDecodeBounds = true
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
        require(outWidth > 0 && outHeight > 0) { "Ảnh không hợp lệ hoặc định dạng không được hỗ trợ" }
    }

    /** MIME type from the image signature; covers are not always JPEG whatever the container says. */
    fun mimeTypeOf(bytes: ByteArray): String {
        fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xFF) ?: -1
        fun ascii(from: Int, text: String) = text.indices.all { at(from + it) == text[it].code }
        return when {
            at(0) == 0xFF && at(1) == 0xD8 -> "image/jpeg"
            at(0) == 0x89 && ascii(1, "PNG") -> "image/png"
            ascii(0, "RIFF") && ascii(8, "WEBP") -> "image/webp"
            ascii(0, "GIF8") -> "image/gif"
            ascii(0, "BM") -> "image/bmp"
            ascii(4, "ftyp") -> "image/heif"
            else -> "image/jpeg"
        }
    }

    fun save(context: Context, bytes: ByteArray, mimeType: String?): ArtworkEntity {
        // Hashing and header parsing need no lock, so parallel scan workers do them concurrently.
        val bounds = imageBounds(bytes)
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val directory = File(context.filesDir, "artwork").apply { check(isDirectory || mkdirs()) }
        // Decoding and re-encoding the thumbnail is the slow part; doing it outside the lock lets
        // parallel sync lanes work on different covers at once.
        val thumbnail = File(directory, "$hash.thumb.jpg")
        val thumbnailBytes = if (thumbnail.exists() && thumbnail.length() > 0L) null else renderThumbnail(bytes, bounds)
        // Same monitor as prune/clearFiles, so a file is never pruned while it is being written.
        return synchronized(this) { saveFiles(directory, bytes, mimeType, bounds, hash, thumbnailBytes) }
    }

    private fun renderThumbnail(bytes: ByteArray, bounds: BitmapFactory.Options): ByteArray {
        var sample = 1
        while (bounds.outWidth / sample > THUMBNAIL_MAX_EDGE || bounds.outHeight / sample > THUMBNAIL_MAX_EDGE) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }) ?: throw IllegalArgumentException("Không thể giải mã ảnh đã chọn")
        return try {
            java.io.ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 84, it)) }.toByteArray()
        } finally { bitmap.recycle() }
    }

    private fun saveFiles(directory: File, bytes: ByteArray, mimeType: String?, bounds: BitmapFactory.Options, hash: String, thumbnailBytes: ByteArray?): ArtworkEntity {
        val original = File(directory, "$hash.image")
        val thumbnail = File(directory, "$hash.thumb.jpg")
        if (!thumbnail.exists() || thumbnail.length() == 0L) {
            // Pruned between the check outside the lock and now: render it here after all.
            val encoded = thumbnailBytes ?: renderThumbnail(bytes, bounds)
            atomicWrite(thumbnail) { it.writeBytes(encoded) }
        }
        if (!original.exists() || original.length() == 0L) atomicWrite(original) { it.writeBytes(bytes) }
        // A freshly returned file may not yet have its database row committed.
        // Refresh only when the file is getting old; every track of an album would otherwise
        // rewrite the same two timestamps. Well inside PRUNE_GRACE_MS.
        val now = System.currentTimeMillis()
        if (now - original.lastModified() > TOUCH_INTERVAL_MS) original.setLastModified(now)
        if (now - thumbnail.lastModified() > TOUCH_INTERVAL_MS) thumbnail.setLastModified(now)
        return ArtworkEntity(
            uri = "artwork://$hash", mimeType = mimeType, data = null,
            updatedAt = now, filePath = original.absolutePath,
            thumbnailPath = thumbnail.absolutePath,
        )
    }

    private fun atomicWrite(target: File, write: (File) -> Unit) {
        val temporary = File.createTempFile("artwork-", ".tmp", target.parentFile)
        try {
            write(temporary)
            check(temporary.renameTo(target)) { "Không thể lưu ảnh bìa" }
        } finally { temporary.delete() }
    }

    fun bytes(entity: ArtworkEntity?): ByteArray? = entity?.filePath?.let(::File)?.takeIf { it.exists() }?.readBytes() ?: entity?.data
    fun thumbnailBytes(entity: ArtworkEntity?): ByteArray? =
        entity?.thumbnailPath?.let(::File)?.takeIf { it.exists() && it.length() <= MAX_DISPLAY_ARTWORK_BYTES }?.readBytes()
    fun displayModel(entity: ArtworkEntity?): Any? = entity?.thumbnailPath?.let(::File)?.takeIf { it.exists() }
        ?: entity?.filePath?.let(::File)?.takeIf { it.exists() }
        ?: entity?.data

    @Synchronized
    fun prune(context: Context, stored: List<ArtworkStoredPaths>) {
        // Pruned files may be cached as row images; read them again from the database.
        ArtworkModels.clear()
        val live = stored.flatMap { listOfNotNull(it.filePath, it.thumbnailPath) }
            .mapTo(HashSet()) { File(it).absolutePath }
        val cutoff = System.currentTimeMillis() - PRUNE_GRACE_MS
        File(context.filesDir, "artwork").listFiles()?.forEach { file ->
            if (file.isFile && file.absolutePath !in live && file.lastModified() < cutoff) runCatching { file.delete() }
        }
    }
}
