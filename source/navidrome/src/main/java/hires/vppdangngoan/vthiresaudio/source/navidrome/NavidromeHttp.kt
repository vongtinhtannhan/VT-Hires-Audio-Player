package hires.vppdangngoan.vthiresaudio.source.navidrome

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object NavidromeHttp {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // The sync asks the one server several things at once (covers, lyric batches); OkHttp's
        // default of 5 requests per host would queue the rest.
        .dispatcher(okhttp3.Dispatcher().apply { maxRequestsPerHost = 12 })
        .build()

    /** callTimeout also covers the response body, so a long download must not inherit it. */
    val downloadClient: OkHttpClient = client.newBuilder().callTimeout(0, TimeUnit.SECONDS).build()
}
