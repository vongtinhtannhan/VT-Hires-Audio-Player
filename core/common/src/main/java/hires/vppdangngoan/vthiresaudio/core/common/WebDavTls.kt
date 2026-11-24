package hires.vppdangngoan.vthiresaudio.core.common

import android.content.Context
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * TLS rules for WebDAV, shared by scanning and playback.
 *
 * A server certificate that no public CA signed (typical for a NAS or router) is refused until the
 * user trusts that exact certificate: the pin is the SHA-256 of the leaf certificate, stored for one
 * `host:port`. Every other server keeps full certificate and hostname checking. A pinned certificate
 * must still be inside its validity period, and if the server later presents a different one the
 * connection fails again so the user sees the new fingerprint instead of trusting it silently.
 * Requests also never leave the origin they started on, so a server cannot make the app send the
 * Basic-auth password to another host.
 */
object WebDavTls {
    private const val PREFS = "webdav_trusted_certs"

    // ---- pin store ----

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(host: String, port: Int) = "${host.lowercase()}:$port"

    fun pinFor(context: Context, host: String, port: Int): String? = prefs(context).getString(key(host, port), null)

    fun trust(context: Context, host: String, port: Int, fingerprint: String) {
        check(prefs(context).edit().putString(key(host, port), normalizeFingerprint(fingerprint)).commit()) { "Could not save the trusted certificate" }
    }

    fun forget(context: Context, host: String, port: Int) { prefs(context).edit().remove(key(host, port)).apply() }

    // ---- fingerprints ----

    /** SHA-256 of the DER certificate as 64 upper-case hex digits. */
    fun fingerprint(certificate: X509Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded).joinToString("") { "%02X".format(it) }

    fun normalizeFingerprint(value: String): String = value.filter { it.isLetterOrDigit() }.uppercase()

    /** `AB:CD:...` for display, so it can be compared with the one the NAS shows. */
    fun formatFingerprint(fingerprint: String): String = normalizeFingerprint(fingerprint).chunked(2).joinToString(":")

    // ---- trust decisions ----

    internal fun systemTrustManager(): X509TrustManager {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        return factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    }

    /** Accepts what the system accepts, plus exactly the one pinned and still valid leaf certificate. */
    class PinnedTrustManager(private val system: X509TrustManager, private val pin: String) : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = system.checkClientTrusted(chain, authType)
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
            try {
                system.checkServerTrusted(chain, authType)
            } catch (error: CertificateException) {
                val leaf = chain.firstOrNull() ?: throw error
                if (fingerprint(leaf) != pin) throw error
                leaf.checkValidity() // an expired pinned certificate is still rejected
            }
        }
        override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
    }

    /**
     * A self-signed NAS certificate rarely names the address it is reached by, so the hostname check
     * is waived only for the pinned certificate on the pinned host.
     */
    internal fun pinnedVerifier(host: String, pin: String, standard: HostnameVerifier): HostnameVerifier = HostnameVerifier { name, session ->
        standard.verify(name, session) ||
            (name.equals(host, ignoreCase = true) && (session.peerCertificates.firstOrNull() as? X509Certificate)?.let { fingerprint(it) } == pin)
    }

    /**
     * Applies the WebDAV rules to [builder]: no cross-origin or https-to-http redirects, and the
     * pinned certificate for [base] when [pin] is set.
     */
    fun hardened(base: HttpUrl, pin: String?, builder: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient.Builder {
        builder.followSslRedirects(false)
        builder.addNetworkInterceptor(Interceptor { chain ->
            val url = chain.request().url
            if (url.host != base.host || url.port != base.port || url.scheme != base.scheme) {
                throw IOException("Blocked a redirect to another server (${url.host}); credentials are only sent to ${base.host}.")
            }
            chain.proceed(chain.request())
        })
        val normalized = pin?.let(::normalizeFingerprint)?.takeIf { it.isNotEmpty() }
        if (base.isHttps && normalized != null) {
            val trustManager = PinnedTrustManager(systemTrustManager(), normalized)
            val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(trustManager), null) }
            builder.sslSocketFactory(context.socketFactory, trustManager)
            builder.hostnameVerifier(pinnedVerifier(base.host, normalized, OkHttpClient().hostnameVerifier))
        }
        return builder
    }

    fun hardened(context: Context, base: HttpUrl, builder: OkHttpClient.Builder = OkHttpClient.Builder()): OkHttpClient.Builder =
        hardened(base, if (base.isHttps) pinFor(context, base.host, base.port) else null, builder)

    // ---- showing the user what they would trust ----

    class Inspection(
        val fingerprint: String,
        val subject: String,
        val issuer: String,
        val notBefore: Date,
        val notAfter: Date,
        /** Signed by a CA the device trusts; false for a self-signed certificate. */
        val chainTrusted: Boolean,
    ) {
        val selfSigned: Boolean get() = subject == issuer
        val expired: Boolean get() = Date().let { it.after(notAfter) || it.before(notBefore) }
    }

    /**
     * Connects, reads the certificate the server presents and aborts the handshake, so nothing is
     * sent and nothing is trusted. Throws if the server cannot be reached or does not speak TLS.
     */
    fun inspect(host: String, port: Int, timeoutMs: Int = 10_000): Inspection {
        val captured = AtomicReference<Pair<Array<X509Certificate>, String>?>(null)
        val capture = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = throw CertificateException("client")
            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
                captured.set(chain.map { it }.toTypedArray() to authType)
                throw CertificateException("inspection only")
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(capture), null) }
        val plain = Socket()
        try {
            plain.connect(InetSocketAddress(host, port), timeoutMs)
            plain.soTimeout = timeoutMs
            // Layering over a connected socket still sends the host name (SNI).
            (context.socketFactory.createSocket(plain, host, port, true) as SSLSocket).use { socket ->
                try { socket.startHandshake() } catch (error: SSLException) { if (captured.get() == null) throw error }
            }
        } finally {
            runCatching { plain.close() }
        }
        val (chain, authType) = captured.get() ?: throw IOException("The server did not present a certificate")
        val leaf = chain.first()
        val trusted = runCatching { systemTrustManager().checkServerTrusted(chain, authType) }.isSuccess
        return Inspection(fingerprint(leaf), leaf.subjectX500Principal.name, leaf.issuerX500Principal.name, leaf.notBefore, leaf.notAfter, trusted)
    }

    /** True when [error] is a certificate or hostname failure the user could resolve by trusting a certificate. */
    fun isCertificateError(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(8).any {
        it is CertificateException || it is CertPathValidatorException ||
            it is javax.net.ssl.SSLPeerUnverifiedException || it is javax.net.ssl.SSLHandshakeException
    }
}
