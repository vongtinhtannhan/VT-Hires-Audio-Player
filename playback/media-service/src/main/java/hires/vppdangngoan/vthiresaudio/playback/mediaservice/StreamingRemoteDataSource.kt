package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import jcifs.SmbRandomAccess
import jcifs.smb.SmbFile
import java.io.EOFException

/** SMB seeks read ranges instead of staging a whole Hi-Res file before play. */
@UnstableApi
internal class SmbStreamingDataSource(private val context: Context) : BaseDataSource(true) {
    private var remote: SmbFile? = null
    private var input: SmbRandomAccess? = null
    private var uri: Uri? = null
    private var remaining = 0L
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        uri = dataSpec.uri
        try {
            remote = smbRemoteFile(context, dataSpec.uri.toString())
            input = requireNotNull(remote).openRandomAccess("r")
            val size = requireNotNull(input).length()
            if (dataSpec.position > size) throw EOFException("SMB seek beyond end of file")
            requireNotNull(input).seek(dataSpec.position)
            remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) size - dataSpec.position else minOf(dataSpec.length, size - dataSpec.position)
            opened = true
            transferStarted(dataSpec)
            return remaining
        } catch (error: Exception) { close(); throw withErrorCode(error) }
    }

    /** Media3 knows nothing about jCIFS errors and would report them all as "unspecified". */
    private fun withErrorCode(error: Exception): Exception =
        if (error is jcifs.CIFSException) androidx.media3.datasource.DataSourceException(error, smbErrorCode(error)) else error

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (Thread.currentThread().isInterrupted) throw java.io.InterruptedIOException("SMB read cancelled")
        val read = try {
            requireNotNull(input).read(buffer, offset, minOf(remaining, length.toLong()).toInt())
        } catch (error: jcifs.CIFSException) { throw withErrorCode(error) }
        if (read < 0) throw EOFException("SMB file ended before the requested range")
        if (read > 0) { remaining -= read; bytesTransferred(read) }
        return read
    }

    override fun getUri(): Uri? = uri
    override fun close() {
        try { input?.close() } finally {
            input = null
            try { remote?.close() } finally {
                remote = null; uri = null
                if (opened) { opened = false; transferEnded() }
            }
        }
    }
}

@UnstableApi
internal class StreamingRemoteDataSource(private val context: Context, private val upstream: DataSource) : DataSource {
    private val listeners = mutableListOf<TransferListener>()
    private var active: DataSource = upstream
    override fun open(dataSpec: DataSpec): Long {
        val mapped = if (dataSpec.uri.scheme == "webdav") {
            val sourceId = requireNotNull(dataSpec.uri.toString().removePrefix("webdav://").substringBefore('/').toLongOrNull())
            val path = dataSpec.uri.toString().removePrefix("webdav://").substringAfter('/', "")
            val request = RemoteMusicSourceResolver.webDavRequest(context, sourceId, path)
            // OkHttp rather than DefaultHttpDataSource so a certificate the user pinned is honoured.
            active = OkHttpRangeDataSource(WebDavPlaybackClients.client(context, request.url), request)
                .also { source -> listeners.forEach(source::addTransferListener) }
            dataSpec.withUri(Uri.parse(request.url.toString()))
        } else {
            active = if (dataSpec.uri.scheme == "smb") SmbStreamingDataSource(context).also { source -> listeners.forEach(source::addTransferListener) } else upstream
            dataSpec
        }
        return active.open(mapped)
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = active.read(buffer, offset, length)
    override fun getUri(): Uri? = active.uri
    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders
    override fun close() = active.close()
    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
        upstream.addTransferListener(transferListener)
    }
}
