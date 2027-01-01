package com.glassprint.scanner.app.data.remote

import com.glassprint.scanner.app.data.remote.model.OpenAiRequest
import com.glassprint.scanner.app.data.remote.model.OpenAiResponse
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

interface OpenAiApiService {
    @POST("v1/chat/completions")
    suspend fun generateCompletion(
        @Header("Authorization") authorization: String,
        @Body request: OpenAiRequest
    ): OpenAiResponse
}
