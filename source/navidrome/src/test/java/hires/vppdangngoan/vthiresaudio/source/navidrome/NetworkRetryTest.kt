package hires.vppdangngoan.vthiresaudio.source.navidrome

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRetryTest {
    private fun status(code: Int) = HttpStatusException(code, "HTTP $code")

    @Test fun lostConnectionsAndBusyServersAreWorthAnotherTry() {
        listOf(SocketTimeoutException(), UnknownHostException(), IOException("unexpected end of stream"),
            RuntimeException(IOException("reset")), status(500), status(503), status(429)).forEach { assertTrue("$it", isTemporaryNetworkError(it)) }
    }

    @Test fun answersThatWillNotChangeAreFinal() {
        listOf(status(401), status(403), status(404), IllegalStateException("Wrong username or password"),
            CacheStorageException("Insufficient free storage"),
            javax.net.ssl.SSLHandshakeException("x").apply { initCause(java.security.cert.CertificateException()) })
            .forEach { assertFalse("$it", isTemporaryNetworkError(it)) }
    }

    @Test fun retrofitErrorsFollowTheirStatus() {
        fun error(code: Int) = retrofit2.HttpException(retrofit2.Response.error<Any>(code, okhttp3.ResponseBody.create(null, "")))
        assertTrue(isTemporaryNetworkError(error(502)))
        assertFalse(isTemporaryNetworkError(error(401)))
    }
}
