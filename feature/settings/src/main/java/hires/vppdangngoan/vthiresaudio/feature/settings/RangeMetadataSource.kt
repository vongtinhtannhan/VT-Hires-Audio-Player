package hires.vppdangngoan.vthiresaudio.feature.settings

import android.media.MediaDataSource
import java.io.IOException

/** Native tag readers can seek without downloading or allocating a complete song. */
internal class RangeMetadataSource(
    private val length: Long,
    private val checkActive: () -> Unit = {},
    private val fetch: (Long, Int) -> ByteArray,
) : MediaDataSource() {
    private val blocks = object : LinkedHashMap<Long, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>?): Boolean = size > 32
    }
    private var transferred = 0L
    private var closed = false
    var budgetExceeded = false
        private set

    @Synchronized
    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        checkActive()
        if (closed) throw IOException("Metadata source closed")
        require(position >= 0 && offset >= 0 && size >= 0 && offset <= buffer.size - size)
        if (size == 0) return 0
        if (length >= 0 && position >= length) return -1
        val start = position / BLOCK_BYTES * BLOCK_BYTES
        val block = blocks[start] ?: run {
            val count = if (length >= 0) minOf(BLOCK_BYTES.toLong(), length - start).toInt() else BLOCK_BYTES
            if (transferred + count > MAX_TRANSFER_BYTES) {
                budgetExceeded = true
                throw IOException("Metadata range budget exceeded (32 MiB)")
            }
            transferred += count
            fetch(start, count).also { bytes ->
                require(bytes.size <= count)
                checkActive()
                blocks[start] = bytes
            }
        }
        val within = (position - start).toInt()
        val count = minOf(size, block.size - within)
        if (count <= 0) return -1
        block.copyInto(buffer, offset, within, within + count)
        return count
    }

    override fun getSize(): Long = length.takeIf { it > 0 } ?: -1
    @Synchronized
    override fun close() { closed = true; blocks.clear() }

    companion object {
        const val BLOCK_BYTES = 64 * 1024
        const val MAX_TRANSFER_BYTES = 32L * 1024 * 1024
    }
}
