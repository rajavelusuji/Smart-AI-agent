package com.example.smartaagent

import okhttp3.OkHttpClient
import org.json.JSONObject
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

data class ChatMessage(val role: String, val content: String)
data class ChatRequest(
    val provider: String,
    val message: String,
    val history: List<ChatMessage> = emptyList()
)
data class ChatResponse(val answer: String? = null, val error: String? = null)
data class ProviderStatus(val openai: Boolean = false, val gemini: Boolean = false)
data class HealthResponse(val ok: Boolean = false, val providers: ProviderStatus? = null)

interface AgentService {
    @GET("health")
    suspend fun health(): HealthResponse

    @POST("chat")
    suspend fun chat(@Body request: ChatRequest): ChatResponse
}

object AgentApi {
    fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().ifEmpty { BuildConfig.API_BASE_URL.trim() }
        val withTrailingSlash = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        require(
            withTrailingSlash.startsWith("https://", ignoreCase = true) ||
                withTrailingSlash.startsWith("http://", ignoreCase = true)
        ) {
            "Server URL must start with http:// or https://"
        }
        return withTrailingSlash
    }

    fun create(baseUrl: String = BuildConfig.API_BASE_URL): AgentService {
        val normalized = normalizeBaseUrl(baseUrl)
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AgentService::class.java)
    }

    fun extractErrorMessage(e: Exception): String {
        return when (e) {
            is HttpException -> {
                val rawBody = try {
                    e.response()?.errorBody()?.string()
                } catch (_: Exception) {
                    null
                }
                val parsed = try {
                    if (!rawBody.isNullOrBlank()) JSONObject(rawBody).optString("error") else null
                } catch (_: Exception) {
                    null
                }
                if (!parsed.isNullOrBlank()) parsed else "Server error (${e.code()}). Check backend logs."
            }
            is IllegalArgumentException -> e.message ?: "Invalid server URL."
            is UnknownHostException -> "Cannot resolve server host. Open Settings to check your Server URL."
            is ConnectException -> "Cannot connect to server. Make sure your backend is running."
            is SocketTimeoutException -> "Server timed out. Please try again."
            else -> e.message ?: "Could not connect. Check your server URL and internet."
        }
    }
}
