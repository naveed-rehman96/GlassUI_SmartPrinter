package com.glassprint.scanner.app.domain.repository

import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

interface QuizRepository {
    suspend fun generateAiQuiz(categories: List<String>, count: Int): List<QuizQuestion>
}
