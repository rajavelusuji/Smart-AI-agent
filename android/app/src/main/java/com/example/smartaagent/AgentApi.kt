package com.example.smartaagent

import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST

data class ChatRequest(val provider: String, val message: String)
data class ChatResponse(val answer: String, val error: String? = null)

interface AgentService {
    @POST("chat")
    suspend fun chat(@Body request: ChatRequest): ChatResponse
}
object AgentApi {
    fun create(): AgentService = Retrofit.Builder()
        .baseUrl(BuildConfig.API_BASE_URL)
        .addConverterFactory(GsonConverterFactory.create())
        .build().create(AgentService::class.java)
}
