package com.glassprint.scanner.app.data.remote.model

import com.google.gson.annotations.SerializedName

data class OpenAiRequest(
    val model: String = "gpt-3.5-turbo",
    val messages: List<Message>,
    @SerializedName("max_tokens") val maxTokens: Int = 4000,
    val temperature: Double = 0.7
) {
    data class Message(
        val role: String,
        val content: String
    )
}
