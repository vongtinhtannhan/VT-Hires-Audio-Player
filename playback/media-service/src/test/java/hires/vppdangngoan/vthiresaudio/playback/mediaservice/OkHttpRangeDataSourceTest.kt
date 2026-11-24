package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], manifest = Config.NONE)
class OkHttpRangeDataSourceTest {
    private val data = ByteArray(1000) { it.toByte() }
    private var server: TestHttpServer? = null
    private var honorRange = true
    private var authorization: String? = null

    @After fun stop() { server?.close() }

    private fun start(): String {
        val created = TestHttpServer { request ->
            if (request.path == "/missing") return@TestHttpServer TestHttpServer.Response(404)
            authorization = request.headers["authorization"]
            val match = request.headers["range"]?.let { Regex("bytes=(\\d+)-(\\d*)").matchEntire(it) }
            if (!honorRange || match == null) TestHttpServer.Response(200, data)
            else {
                val from = match.groupValues[1].toInt()
                val to = match.groupValues[2].toIntOrNull()?.coerceAtMost(data.lastIndex) ?: data.lastIndex
                if (from >= data.size) TestHttpServer.Response(416)
                else TestHttpServer.Response(206, data.copyOfRange(from, to + 1), mapOf("Content-Range" to "bytes $from-$to/${data.size}"))
            }
        }
        server = created
        return "http://127.0.0.1:${created.port}"
    }

    private fun source(base: String, path: String = "/ok") =
        OkHttpRangeDataSource(OkHttpClient(), Request.Builder().url(base + path).header("Authorization", "Basic abc").build())

    private fun spec(base: String, position: Long = 0, length: Long = C.LENGTH_UNSET.toLong(), path: String = "/ok") =
        DataSpec.Builder().setUri(Uri.parse(base + path)).setPosition(position).setLength(length).build()

    private fun readAll(source: OkHttpRangeDataSource): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(128)
        while (true) {
            val read = source.read(buffer, 0, buffer.size)
            if (read == C.RESULT_END_OF_INPUT) return out.toByteArray()
            out.write(buffer, 0, read)
        }
    }

    @Test fun readsARequestedRangeAndSendsTheCredentials() {
        val base = start()
        val source = source(base)
        assertEquals(50L, source.open(spec(base, position = 100, length = 50)))
        assertArrayEquals(data.copyOfRange(100, 150), readAll(source))
        source.close()
        assertEquals("Basic abc", authorization)
    }

    @Test fun openEndedReadRunsToTheEndAndReportsTheRemainingLength() {
        val base = start()
        val source = source(base)
        assertEquals(900L, source.open(spec(base, position = 100)))
        assertArrayEquals(data.copyOfRange(100, 1000), readAll(source))
        source.close()
    }

    @Test fun wholeFileWithoutARange() {
        val base = start()
        val source = source(base)
        assertEquals(1000L, source.open(spec(base)))
        assertArrayEquals(data, readAll(source))
        source.close()
    }

    @Test fun aServerThatIgnoresRangeIsSkippedForwardInstead() {
        honorRange = false
        val base = start()
        val source = source(base)
        assertEquals(50L, source.open(spec(base, position = 300, length = 50)))
        assertArrayEquals(data.copyOfRange(300, 350), readAll(source))
        source.close()
        val open = source(base)
        assertEquals(700L, open.open(spec(base, position = 300)))
        assertArrayEquals(data.copyOfRange(300, 1000), readAll(open))
        open.close()
    }

    @Test fun positionPastTheEndIsReportedAsOutOfRange() {
        val base = start()
        try {
            source(base).open(spec(base, position = 5_000, length = 10))
            fail()
        } catch (error: DataSourceException) {
            assertEquals(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, error.reason)
        }
    }

    @Test fun errorStatusBecomesAnInvalidResponseCode() {
        val base = start()
        try {
            source(base, "/missing").open(spec(base, path = "/missing"))
            fail()
        } catch (error: HttpDataSource.InvalidResponseCodeException) {
            assertEquals(404, error.responseCode)
        }
    }

    @Test fun readingAfterTheLengthIsExhaustedEndsTheInput() {
        val base = start()
        val source = source(base)
        source.open(spec(base, position = 0, length = 10))
        val buffer = ByteArray(64)
        assertEquals(10, source.read(buffer, 0, buffer.size))
        assertEquals(C.RESULT_END_OF_INPUT, source.read(buffer, 0, buffer.size))
        source.close()
    }
}
