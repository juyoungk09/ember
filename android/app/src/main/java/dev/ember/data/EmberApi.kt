package dev.ember.data

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

interface EmberApi {
    @GET("v1/status")
    suspend fun status(@Header("Authorization") auth: String): StatusResponse

    @GET("v1/history")
    suspend fun history(
        @Header("Authorization") auth: String,
        @Query("metric") metric: String,
        @Query("minutes") minutes: Int,
    ): HistoryResponse

    @GET("v1/services/{name}")
    suspend fun service(@Header("Authorization") auth: String, @Path("name") name: String): ServiceDetail

    @POST("v1/services/{name}/restart")
    suspend fun restart(@Header("Authorization") auth: String, @Path("name") name: String): RestartResponse
}

val EmberJson = Json { ignoreUnknownKeys = true }

object ApiFactory {
    private val client = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.SECONDS) // 명세서 3.4
        .build()

    // 다시 시작은 컨테이너가 멈출 때까지 기다리므로 길게 둔다 (에이전트 쪽 최대 30초).
    private val slowClient = client.newBuilder()
        .callTimeout(40, TimeUnit.SECONDS)
        .readTimeout(40, TimeUnit.SECONDS)
        .build()

    fun create(baseUrl: String, slow: Boolean = false): EmberApi = Retrofit.Builder()
        .baseUrl(if (baseUrl.endsWith("/")) baseUrl else "$baseUrl/")
        .client(if (slow) slowClient else client)
        .addConverterFactory(EmberJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(EmberApi::class.java)
}
