package com.glassprint.scanner.app.presentation.quizzes.viewModels

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.glassprint.scanner.app.data.repository.QuizRepositoryImpl
import com.glassprint.scanner.app.domain.usecase.GenerateAiQuizUseCase
import com.glassprint.scanner.app.presentation.quizzes.helpers.DailyLimitManager
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion
import kotlinx.coroutines.launch

class QuizzesViewModel(application: Application) : AndroidViewModel(application) {

    val selectedCategories = MutableLiveData<MutableSet<String>>(mutableSetOf())
    val questionCount = MutableLiveData<Int>(10)
    val aiGenerationState = MutableLiveData<AiGenerationState>(AiGenerationState.Idle)
    val remainingGenerations = MutableLiveData<Int>()
    val customTopics = MutableLiveData<MutableList<String>>(mutableListOf())

    private val dailyLimitManager = DailyLimitManager(application)
    private val generateAiQuizUseCase = GenerateAiQuizUseCase(QuizRepositoryImpl())

    init {
        refreshRemainingCount()
    }

    fun toggleCategory(category: String) {
        val current = selectedCategories.value ?: mutableSetOf()
        if (current.contains(category)) current.remove(category) else current.add(category)
        selectedCategories.value = current
    }

    fun setCount(count: Int) {
        questionCount.value = count.coerceIn(1, 40)
    }

    fun addCustomTopic(topic: String) {
        val trimmed = topic.trim()
        if (trimmed.isEmpty()) return
        val existing = customTopics.value ?: mutableListOf()
        if (existing.any { it.equals(trimmed, ignoreCase = true) }) return
        existing.add(trimmed)
        customTopics.value = existing
        val cats = selectedCategories.value ?: mutableSetOf()
        cats.add(trimmed)
        selectedCategories.value = cats
    }

    fun removeCustomTopic(topic: String) {
        val existing = customTopics.value ?: mutableListOf()
        existing.remove(topic)
        customTopics.value = existing
        val cats = selectedCategories.value ?: mutableSetOf()
        cats.remove(topic)
        selectedCategories.value = cats
    }

    fun generateAiQuiz(categories: List<String>, count: Int) {
        if (!dailyLimitManager.canGenerate()) {
            aiGenerationState.value = AiGenerationState.LimitExceeded(
                used = dailyLimitManager.getUsedCount(),
                max = DailyLimitManager.MAX_DAILY_LIMIT
            )
            return
        }
        aiGenerationState.value = AiGenerationState.Loading
        viewModelScope.launch {
            val result = generateAiQuizUseCase(categories, count)
            if (result.isSuccess) {
                dailyLimitManager.recordGeneration()
                refreshRemainingCount()
                aiGenerationState.value = AiGenerationState.Success(result.getOrNull() ?: emptyList())
            } else {
                aiGenerationState.value = AiGenerationState.Error(
                    result.exceptionOrNull()?.message ?: "Unknown error"
                )
            }
        }
    }

    fun resetAiState() {
        aiGenerationState.value = AiGenerationState.Idle
    }

    private fun refreshRemainingCount() {
        remainingGenerations.value = dailyLimitManager.getRemainingCount()
    }

    sealed class AiGenerationState {
        object Idle : AiGenerationState()
        object Loading : AiGenerationState()
        data class Success(val questions: List<QuizQuestion>) : AiGenerationState()
        data class Error(val message: String) : AiGenerationState()
        data class LimitExceeded(val used: Int, val max: Int) : AiGenerationState()
    }
}
