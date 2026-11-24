package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import hires.vppdangngoan.vthiresaudio.core.common.WebDavTls
import java.io.IOException
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Real handshakes against a local HTTPS server with a self-signed certificate (no Android runtime needed). */
class WebDavTlsTest {
    private val servers = mutableListOf<TestHttpServer>()

    @After fun stop() { servers.forEach { it.close() } }

    private fun keyStore(resource: String): KeyStore = KeyStore.getInstance("PKCS12").apply {
        this@WebDavTlsTest.javaClass.classLoader!!.getResourceAsStream(resource)!!.use { load(it, "changeit".toCharArray()) }
    }

    private fun certificate(resource: String) = keyStore(resource).getCertificate("server") as X509Certificate

    private fun serve(tls: Boolean, handler: (TestHttpServer.Request) -> TestHttpServer.Response): Int {
        val context = if (tls) {
            val keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keyStore("selfsigned.p12"), "changeit".toCharArray()) }
            SSLContext.getInstance("TLS").apply { init(keys.keyManagers, null, null) }
        } else null
        return TestHttpServer(context, handler).also { servers += it }.port
    }

    private fun tlsServer(body: String = "hello") = serve(true) { TestHttpServer.Response(200, body.toByteArray()) }

    private fun client(port: Int, pin: String?, scheme: String = "https") =
        WebDavTls.hardened("$scheme://127.0.0.1:$port/".toHttpUrl(), pin, OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS)).build()

    private fun get(client: OkHttpClient, port: Int, scheme: String = "https"): String =
        client.newCall(Request.Builder().url("$scheme://127.0.0.1:$port/").build()).execute().use { it.body!!.string() }

    @Test fun selfSignedServerIsRefusedUntilItsCertificateIsPinned() {
        val port = tlsServer()
        try {
            get(client(port, pin = null), port)
            fail("An untrusted self-signed certificate must be refused")
        } catch (error: IOException) {
            assertTrue(WebDavTls.isCertificateError(error))
        }
    }

    @Test fun pinnedCertificateIsAcceptedEvenThoughTheNameDoesNotMatch() {
        val port = tlsServer("music")
        // The certificate says CN=localhost but the server is reached as 127.0.0.1.
        val pin = WebDavTls.fingerprint(certificate("selfsigned.p12"))
        assertEquals("music", get(client(port, pin), port))
        // Colons and lower case, as shown on a NAS, are the same pin.
        assertEquals("music", get(client(port, WebDavTls.formatFingerprint(pin).lowercase()), port))
    }

    @Test fun aDifferentPinIsRefused() {
        val port = tlsServer()
        val other = WebDavTls.fingerprint(certificate("expired.p12"))
        try {
            get(client(port, other), port)
            fail("A pin for another certificate must not trust this server")
        } catch (error: IOException) {
            assertTrue(WebDavTls.isCertificateError(error))
        }
    }

    @Test fun inspectionReportsTheFingerprintWithoutTrustingAnything() {
        val port = tlsServer()
        val info = WebDavTls.inspect("127.0.0.1", port)
        assertEquals(WebDavTls.fingerprint(certificate("selfsigned.p12")), info.fingerprint)
        assertTrue(info.selfSigned)
        assertFalse(info.chainTrusted)
        assertFalse(info.expired)
        // Inspecting did not pin anything: the plain client still refuses.
        try { get(client(port, null), port); fail() } catch (_: IOException) { }
    }

    @Test fun fingerprintFormatting() {
        assertEquals("AB:CD:01", WebDavTls.formatFingerprint("abcd01"))
        assertEquals("ABCD01", WebDavTls.normalizeFingerprint("ab:cd:01"))
        assertEquals(64, WebDavTls.fingerprint(certificate("selfsigned.p12")).length)
    }

    private val rejectingSystem = object : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException("not a public CA")
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    @Test fun trustManagerAcceptsOnlyTheExactPinnedLeaf() {
        val cert = certificate("selfsigned.p12")
        WebDavTls.PinnedTrustManager(rejectingSystem, WebDavTls.fingerprint(cert)).checkServerTrusted(arrayOf(cert), "RSA")
        try {
            WebDavTls.PinnedTrustManager(rejectingSystem, "00".repeat(32)).checkServerTrusted(arrayOf(cert), "RSA")
            fail()
        } catch (_: CertificateException) { }
    }

    @Test fun anExpiredPinnedCertificateIsStillRejected() {
        val expired = certificate("expired.p12")
        assertNotNull(expired)
        try {
            WebDavTls.PinnedTrustManager(rejectingSystem, WebDavTls.fingerprint(expired)).checkServerTrusted(arrayOf(expired), "RSA")
            fail("expired certificates cannot be trusted")
        } catch (_: CertificateException) { }
    }

    @Test fun aRedirectToAnotherOriginIsBlockedSoCredentialsStayHome() {
        val target = serve(false) { TestHttpServer.Response(200, "elsewhere".toByteArray()) }
        val origin = serve(false) { TestHttpServer.Response(302, headers = mapOf("Location" to "http://127.0.0.1:$target/")) }
        try {
            get(client(origin, null, "http"), origin, "http")
            fail("The redirect must not be followed")
        } catch (error: IOException) {
            assertTrue(error.message.orEmpty().contains("another server"))
        }
    }

    @Test fun aRedirectOnTheSameOriginStillWorks() {
        val port = serve(false) { request ->
            if (request.path == "/") TestHttpServer.Response(301, headers = mapOf("Location" to "/dav/")) else TestHttpServer.Response(200, "ok".toByteArray())
        }
        assertEquals("ok", get(client(port, null, "http"), port, "http"))
    }
}
