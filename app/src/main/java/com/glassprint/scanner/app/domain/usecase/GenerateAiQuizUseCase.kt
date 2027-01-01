package com.glassprint.scanner.app.domain.usecase

import com.glassprint.scanner.app.domain.repository.QuizRepository
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

class GenerateAiQuizUseCase(private val repository: QuizRepository) {
    suspend operator fun invoke(categories: List<String>, count: Int): Result<List<QuizQuestion>> {
        return try {
            val questions = repository.generateAiQuiz(categories, count)
            if (questions.isEmpty()) {
                Result.failure(Exception("No questions were generated"))
            } else {
                Result.success(questions)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
