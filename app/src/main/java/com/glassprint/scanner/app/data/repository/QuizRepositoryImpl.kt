package com.glassprint.scanner.app.data.repository

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.glassprint.scanner.app.NativeKeys
import com.glassprint.scanner.app.data.remote.OpenAiRetrofitClient
import com.glassprint.scanner.app.data.remote.model.OpenAiRequest
import com.glassprint.scanner.app.domain.repository.QuizRepository
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

class QuizRepositoryImpl : QuizRepository {

    private val apiService = OpenAiRetrofitClient.apiService
    private val gson = Gson()

    override suspend fun generateAiQuiz(categories: List<String>, count: Int): List<QuizQuestion> {
        val topicsText = categories.joinToString(", ")
        val prompt = """Generate exactly $count multiple-choice quiz questions for topics: $topicsText.
Return ONLY a valid JSON array with no markdown, no extra text, no explanations. Use this exact format:
[{"question":"...","options":["option1","option2","option3","option4"],"correctAnswerIndex":0,"category":"..."}]
Rules:
- Each question must have exactly 4 options
- correctAnswerIndex must be 0, 1, 2, or 3
- Make questions diverse, educational and engaging
- category must be one of: $topicsText"""

        val request = OpenAiRequest(
            model = "gpt-3.5-turbo",
            messages = listOf(
                OpenAiRequest.Message(role = "system", content = "You are a quiz generator. Always respond with valid JSON only, no explanations."),
                OpenAiRequest.Message(role = "user", content = prompt)
            ),
            maxTokens = 4000,
            temperature = 0.7
        )

        val response = apiService.generateCompletion(
            authorization = "Bearer ${NativeKeys.getOpenAiKey()}",
            request = request
        )

        val content = response.choices.firstOrNull()?.message?.content
            ?: throw Exception("Empty response from AI")

        return parseQuizJson(content)
    }

    private fun parseQuizJson(content: String): List<QuizQuestion> {
        val startIndex = content.indexOf('[')
        val endIndex = content.lastIndexOf(']')
        if (startIndex == -1 || endIndex == -1 || endIndex <= startIndex) {
            throw Exception("Could not find JSON array in AI response")
        }
        val jsonArrayString = content.substring(startIndex, endIndex + 1)
        val jsonArray = gson.fromJson(jsonArrayString, JsonArray::class.java)

        return jsonArray.mapIndexed { index, element ->
            val obj = element.asJsonObject
            val options = obj.getAsJsonArray("options").map { it.asString }
            QuizQuestion(
                id = index + 1,
                question = obj.get("question").asString,
                options = options,
                correctAnswerIndex = obj.get("correctAnswerIndex").asInt.coerceIn(0, 3),
                category = obj.get("category").asString
            )
        }
    }
}
