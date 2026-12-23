package hires.vppdangngoan.vthiresaudio.source.navidrome

import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.WorkRequest
import java.io.IOException
import java.util.concurrent.TimeUnit

/** The server answered with an error status. */
class HttpStatusException(val code: Int, message: String) : IOException(message)

/** The device's storage, not the network, stopped a download. */
class CacheStorageException(message: String) : IOException(message)

/** Attempts after the first one; with [waitForNetwork]'s backoff they spread over about 15 minutes. */
const val MAX_NETWORK_RETRIES = 5

/** True when trying again later can help: a lost connection, a timeout, a busy or restarting server. */
fun isTemporaryNetworkError(error: Throwable): Boolean {
    val chain = generateSequence(error) { it.cause }.take(16).toList()
    val status = chain.firstNotNullOfOrNull { (it as? HttpStatusException)?.code ?: (it as? retrofit2.HttpException)?.code() }
    if (status != null) return status >= 500 || status == 429 || status == 408
    if (chain.any { it is CacheStorageException || it is java.io.FileNotFoundException || it is java.security.cert.CertificateException || it is javax.net.ssl.SSLPeerUnverifiedException }) return false
    return chain.any { it is IOException }
}

/**
 * Makes work wait for a connection and space out its retries. NetworkType.CONNECTED would demand a
 * network with verified internet, which a home NAS or a car's own Wi-Fi may not have, so any network
 * will do; before Android 9 that cannot be expressed and only the retries apply.
 */
fun <B : WorkRequest.Builder<B, *>> waitForNetwork(builder: B): B {
    if (Build.VERSION.SDK_INT >= 28) {
        val anyNetwork = NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build()
        builder.setConstraints(Constraints.Builder().setRequiredNetworkRequest(anyNetwork, NetworkType.CONNECTED).build())
    }
    return builder.setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
}
