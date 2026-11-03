package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import kotlinx.coroutines.runBlocking
import java.io.File

/** Resolves only the item Media3 actually opens, on its loader thread. */
@UnstableApi
internal class PlaybackDataSource(private val upstream: DataSource, private val resolve: (Uri) -> Uri) : DataSource {
    constructor(context: Context, upstream: DataSource) : this(StreamingRemoteDataSource(context, upstream), { uri ->
        val resolved = runBlocking { resolvePlaybackDataUri(context, uri.toString()) }
        NavidromeStreamingSettings.recordResolution(uri.toString(), resolved)
        Uri.parse(resolved)
    })
    private var leased: File? = null

    override fun open(dataSpec: DataSpec): Long = openResolved(dataSpec, retry = true)

    private fun openResolved(dataSpec: DataSpec, retry: Boolean): Long {
        val resolved = resolve(dataSpec.uri)
        val file = if (resolved.scheme == "file") resolved.path?.let(::File) else null
        synchronized(PlaybackCacheFiles.lock) {
            file?.let { PlaybackCacheFiles.acquire(it); leased = it }
        }
        return try {
            upstream.open(dataSpec.withUri(resolved))
        } catch (error: Exception) {
            close()
            if (retry && file != null && !file.exists()) return openResolved(dataSpec, retry = false)
            throw error
        }
    }

    override fun close() {
        try { upstream.close() } finally {
            synchronized(PlaybackCacheFiles.lock) {
                leased?.let(PlaybackCacheFiles::release)
                leased = null
            }
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = upstream.read(buffer, offset, length)
    override fun getUri(): Uri? = upstream.uri
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders
    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    class Factory(private val context: Context, private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = PlaybackDataSource(context.applicationContext, upstream.createDataSource())
    }
}

/** Files open in a renderer must not be evicted while another item is prepared. */
object PlaybackCacheFiles {
    val lock = Any()
    private val references = mutableMapOf<String, Int>()
    fun acquire(file: File) { references[file.absolutePath] = (references[file.absolutePath] ?: 0) + 1 }
    fun release(file: File) {
        val count = (references[file.absolutePath] ?: 1) - 1
        if (count <= 0) references.remove(file.absolutePath) else references[file.absolutePath] = count
    }
    fun inUse(file: File): Boolean = synchronized(lock) { references.containsKey(file.absolutePath) }
    fun deleteIfUnused(file: File): Boolean = synchronized(lock) {
        if (references.containsKey(file.absolutePath)) false else !file.exists() || file.delete()
    }
}
