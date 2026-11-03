package hires.vppdangngoan.vthiresaudio.source.navidrome

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

class NavidromeClient(serverUrl: String) {
    private val httpClient = NavidromeHttp.client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(35, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    val api: NavidromeApi = Retrofit.Builder()
        .baseUrl(serverUrl.trimEnd('/') + "/")
        .client(httpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(NavidromeApi::class.java)
}
