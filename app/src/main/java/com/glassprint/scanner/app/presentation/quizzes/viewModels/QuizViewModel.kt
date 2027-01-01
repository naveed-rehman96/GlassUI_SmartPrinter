package com.glassprint.scanner.app.presentation.quizzes.viewModels

import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import com.glassprint.scanner.app.presentation.quizzes.dataSource.QuizDataSource
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

class QuizViewModel : ViewModel() {

    val questions = MutableLiveData<List<QuizQuestion>>(emptyList())

    fun loadQuiz(categories: List<String>, count: Int) {
        if (questions.value?.isNotEmpty() == true) return
        val all = mutableListOf<QuizQuestion>()
        categories.forEach { all.addAll(QuizDataSource.getQuestionsByCategory(it)) }
        val capped = count.coerceIn(1, 40)
        questions.value = all.shuffled().take(capped).mapIndexed { idx, q -> q.copy(id = idx + 1) }
    }

    fun setAiQuestions(aiQuestions: List<QuizQuestion>) {
        questions.value = aiQuestions.mapIndexed { idx, q -> q.copy(id = idx + 1) }
    }
}
