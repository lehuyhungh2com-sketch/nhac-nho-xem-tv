package com.nhaccon.phone.data

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

interface TvApiService {
    @POST("pair")
    suspend fun pair(@Body request: PairRequest): Response<PairResponse>

    @POST("pair-pin")
    suspend fun pairWithPin(@Body request: PairPinRequest): Response<PairResponse>

    @GET("status")
    suspend fun getStatus(@Header("Authorization") authHeader: String): Response<TvStatusResponse>

    @POST("message")
    suspend fun sendMessage(
        @Header("Authorization") authHeader: String,
        @Body request: MessageRequest
    ): Response<SimpleResponse>

    @POST("alert")
    suspend fun triggerAlert(
        @Header("Authorization") authHeader: String
    ): Response<SimpleResponse>

    @POST("limit")
    suspend fun updateLimit(
        @Header("Authorization") authHeader: String,
        @Body request: LimitRequest
    ): Response<TvStatusResponse>

    @POST("settings")
    suspend fun updateSettings(
        @Header("Authorization") authHeader: String,
        @Body request: SettingsRequest
    ): Response<TvStatusResponse>

    @POST("timer")
    suspend fun setTimer(
        @Header("Authorization") authHeader: String,
        @Body request: TimerRequest
    ): Response<TvStatusResponse>
}

interface GitHubUpdateApi {
    @GET("repos/{owner}/{repo}/releases/latest")
    suspend fun getLatestRelease(
        @Path("owner") owner: String,
        @Path("repo") repo: String
    ): Response<GitHubReleaseResponse>
}

interface SonyBraviaApi {
    @POST("sony/system")
    suspend fun setPowerStatus(
        @Header("X-Auth-PSK") psk: String,
        @Body request: SonyPowerRequest
    ): Response<SonyPowerResponse>
}

object TvApiClient {
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .addInterceptor(loggingInterceptor)
        .build()

    fun create(ip: String, port: Int): TvApiService {
        val normalizedIp = normalizeHost(ip)
        val baseUrl = "http://$normalizedIp:$port/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TvApiService::class.java)
    }

    fun createSonyApi(ip: String): SonyBraviaApi {
        val normalizedIp = normalizeHost(ip)
        val baseUrl = "http://$normalizedIp/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(SonyBraviaApi::class.java)
    }

    private fun normalizeHost(ip: String): String {
        return ip.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore('/')
            .substringBefore(':')
            .trim()
    }

    val githubUpdateApi: GitHubUpdateApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GitHubUpdateApi::class.java)
    }
}
