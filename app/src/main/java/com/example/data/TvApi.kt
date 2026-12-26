package com.example.data

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

interface TvApiService {
    @POST("pair")
    suspend fun pair(@Body request: PairRequest): Response<PairResponse>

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
        val normalizedIp = ip.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val baseUrl = "http://$normalizedIp:$port/"
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(TvApiService::class.java)
    }
}
