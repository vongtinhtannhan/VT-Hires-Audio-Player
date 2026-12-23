package hires.vppdangngoan.vthiresaudio.source.navidrome

import java.io.File
import java.io.IOException
import java.io.InputStream

/** A failed/oversized download never becomes a playable cache entry. */
fun writeCacheFile(target: File, maxBytes: Long = Long.MAX_VALUE, input: () -> InputStream): File {
    require(maxBytes >= 0)
    target.parentFile?.mkdirs()
    val partial = File.createTempFile(target.name, ".part", target.parentFile)
    try {
        var total = 0L
        input().use { source ->
            partial.outputStream().use { output ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("Download interrupted")
                    val count = source.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    if (count > maxBytes - total) throw CacheStorageException("Cache size limit exceeded")
                    if (partial.usableSpace < count + 16L * 1024 * 1024) throw CacheStorageException("Insufficient free storage")
                    output.write(buffer, 0, count)
                    total += count
                }
                output.fd.sync()
            }
        }
        if (total == 0L) throw IOException("Empty download")
        if (!partial.renameTo(target)) throw CacheStorageException("Cannot finalize cache file")
        return target
    } finally { partial.delete() }
}
