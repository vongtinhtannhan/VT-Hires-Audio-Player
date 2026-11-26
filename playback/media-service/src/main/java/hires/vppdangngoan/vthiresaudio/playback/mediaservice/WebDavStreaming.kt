package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import hires.vppdangngoan.vthiresaudio.core.common.WebDavTls
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** One OkHttp client per WebDAV origin and pin, so a trusted self-signed certificate applies to playback too. */
internal object WebDavPlaybackClients {
    private val clients = ConcurrentHashMap<String, OkHttpClient>()

    fun client(context: Context, url: HttpUrl): OkHttpClient {
        val pin = if (url.isHttps) WebDavTls.pinFor(context, url.host, url.port) else null
        val origin = "${url.scheme}://${url.host}:${url.port}|"
        val key = origin + pin
        clients[key]?.let { return it }
        // A changed pin replaces the origin's client; the old one would never be used again.
        clients.keys.filter { it.startsWith(origin) && it != key }.forEach { stale ->
            clients.remove(stale)?.let { old -> old.dispatcher.executorService.shutdown(); old.connectionPool.evictAll() }
        }
        return clients.getOrPut(key) {
            WebDavTls.hardened(
                url, pin,
                OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS),
            ).build()
        }
    }
}

/**
 * Range reads over OkHttp, used for WebDAV so playback can honour a pinned certificate (Media3's
 * built-in HTTP data source offers no way to). The request carries the credentials; the Range header is
 * added here. A server that ignores Range and answers 200 is handled by skipping to the position.
 */
@UnstableApi
internal class OkHttpRangeDataSource(private val client: OkHttpClient, private val request: Request) : BaseDataSource(true) {
    private var response: Response? = null
    private var input: InputStream? = null
    private var uri: Uri? = null
    private var remaining = C.LENGTH_UNSET.toLong()
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        try {
            val builder = request.newBuilder()
            if (dataSpec.position != 0L || dataSpec.length != C.LENGTH_UNSET.toLong()) {
                val end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) (dataSpec.position + dataSpec.length - 1).toString() else ""
                builder.header("Range", "bytes=${dataSpec.position}-$end")
            }
            val received = client.newCall(builder.build()).execute()
            response = received
            if (received.code == 416) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            if (!received.isSuccessful) {
                throw HttpDataSource.InvalidResponseCodeException(received.code, received.message, null, emptyMap(), dataSpec, ByteArray(0))
            }
            val body = received.body ?: throw IOException("WebDAV returned an empty response")
            val stream = body.byteStream()
            input = stream
            val ignoredRange = received.code == 200 && dataSpec.position > 0
            if (ignoredRange) skipFully(stream, dataSpec.position)
            val available = body.contentLength().takeIf { it >= 0 }?.let { it - if (ignoredRange) dataSpec.position else 0L }
            remaining = when {
                dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
                available != null -> available
                else -> C.LENGTH_UNSET.toLong()
            }
            opened = true
            transferStarted(dataSpec)
            return remaining
        } catch (error: Exception) {
            close()
            throw error
        }
    }

    private fun skipFully(stream: InputStream, count: Long) {
        var left = count
        val scratch = ByteArray(16 * 1024)
        while (left > 0) {
            val skipped = stream.skip(left)
            if (skipped > 0) { left -= skipped; continue }
            val read = stream.read(scratch, 0, minOf(scratch.size.toLong(), left).toInt())
            if (read < 0) throw DataSourceException(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
            left -= read
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val wanted = if (remaining == C.LENGTH_UNSET.toLong()) length else minOf(remaining, length.toLong()).toInt()
        val read = requireNotNull(input).read(buffer, offset, wanted)
        if (read < 0) {
            if (remaining != C.LENGTH_UNSET.toLong()) throw EOFException()
            return C.RESULT_END_OF_INPUT
        }
        if (remaining != C.LENGTH_UNSET.toLong()) remaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try { input?.close() } catch (_: IOException) { }
        try { response?.close() } catch (_: Exception) { }
        input = null
        response = null
        uri = null
        if (opened) { opened = false; transferEnded() }
    }
}
