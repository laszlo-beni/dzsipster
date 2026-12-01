package com.example.hitsterclone.data

import com.example.hitsterclone.BuildConfig
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

interface HitsterApi {
    @GET("cards/{id}")
    suspend fun card(@Path("id") id: String): Card
}

object HitsterClient {

    private val moshi: Moshi = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()

    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .addInterceptor(HttpLoggingInterceptor().apply {
            level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC
            else HttpLoggingInterceptor.Level.NONE
        })
        .build()

    val api: HitsterApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.SERVER_BASE_URL)
            .client(http)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(HitsterApi::class.java)
    }
}

class HitsterRepository(private val api: HitsterApi = HitsterClient.api) {

    /**
     * Resolves the scanned QR contents to a [Card]. Accepts either bare IDs
     * (`a7k2p9`) or full URLs (`https://your.server/c/a7k2p9`).
     */
    suspend fun lookup(scanned: String): Result<Card> = runCatching {
      /*  val id = scanned.substringAfterLast('/').substringBefore('?').trim()
        require(id.isNotEmpty()) { "empty card id" }
      */
        val id = CardCode.normalize(scanned) ?: error("empty card id")
        api.card(id)
    }
}
