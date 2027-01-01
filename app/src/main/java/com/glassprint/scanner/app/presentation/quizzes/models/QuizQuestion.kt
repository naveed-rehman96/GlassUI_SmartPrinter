package com.glassprint.scanner.app.presentation.quizzes.models

import java.io.Serializable

data class QuizQuestion(
    val id: Int,
    val question: String,
    val options: List<String>,
    val correctAnswerIndex: Int,
    val category: String
) : Serializable