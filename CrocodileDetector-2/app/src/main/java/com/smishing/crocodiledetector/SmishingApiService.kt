package com.smishing.crocodiledetector

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

// ── 요청 ──────────────────────────────────────────────────────
data class UrlCheckRequest(
    val url: String
)

// ── 응답 ──────────────────────────────────────────────────────
data class UrlCheckResponse(
    val verdict: String,
    val verdict_ko: String,
    val verdict_reason: String,

    val submitted_url: String,
    val domain: String,
    val final_url: String?,
    val is_redirected: Boolean,

    val urlscan_score: Int?,
    val urlscan_success: Boolean,

    val creation_date: String?,
    val domain_age_days: Int?,

    val screenshot_url: String?,
    val server_country: String?,
    val analyzed_at: String
)

// ── Retrofit 인터페이스 ────────────────────────────────────────
interface SmishingApiService {

    @POST("analyze/url")
    suspend fun analyzeUrl(@Body request: UrlCheckRequest): UrlCheckResponse

    @GET("health")
    suspend fun health(): Map<String, Any>  // 콜드스타트 워밍업용
}

// ── 클라이언트 싱글톤 ──────────────────────────────────────────
object SmishingApiClient {

    private const val BASE_URL = "https://crocodile-backend.onrender.com/"

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)   // 콜드스타트 20s + 폴링 60s 여유
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    val service: SmishingApiService = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(SmishingApiService::class.java)
}