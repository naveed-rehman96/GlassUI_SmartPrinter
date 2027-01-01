package com.glassprint.scanner.app.presentation.quizzes.ui.activities

import android.os.Bundle
import android.view.View
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityViewQuizBinding
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion
import com.glassprint.scanner.app.presentation.quizzes.viewModels.QuizViewModel
import com.glassprint.scanner.app.presentation.quizzes.ui.fragments.AnswerSheetFragment
import com.glassprint.scanner.app.presentation.quizzes.ui.fragments.QuestionSheetFragment

class ViewQuizActivity : AppCompatActivity() {

    private val quizViewModel: QuizViewModel by viewModels()
    private lateinit var binding: ActivityViewQuizBinding

    private var activeTab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityViewQuizBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        @Suppress("UNCHECKED_CAST")
        val aiQuestions = try {
            intent.getSerializableExtra(EXTRA_AI_QUESTIONS) as? ArrayList<QuizQuestion>
        } catch (e: Exception) {
            null
        }

        if (aiQuestions != null) {
            quizViewModel.setAiQuestions(aiQuestions)
        } else {
            val categories = intent.getStringArrayListExtra("categories") ?: arrayListOf("General Knowledge")
            val count = intent.getIntExtra("count", 10)
            quizViewModel.loadQuiz(categories, count)
        }

        if (savedInstanceState == null) {
            showFragment(QuestionSheetFragment(), 0)
        }

        binding.tabQuestionSheet.setOnClickListener { showFragment(QuestionSheetFragment(), 0) }
        binding.tabAnswerSheet.setOnClickListener { showFragment(AnswerSheetFragment(), 1) }

        binding.btnPreviewPrint.setOnClickListener {
            val questions = quizViewModel.questions.value ?: emptyList()
            if (questions.isEmpty()) return@setOnClickListener
            startActivity(QuizPreviewActivity.createIntent(this, questions, includeAnswers = activeTab == 1))
        }
    }

    private fun showFragment(fragment: Fragment, tabIndex: Int) {
        activeTab = tabIndex
        supportFragmentManager.beginTransaction()
            .replace(R.id.view_quiz_fragment_container, fragment)
            .commit()
        updateTabUi(tabIndex)
    }

    private fun updateTabUi(selectedTab: Int) {
        val primaryColor = getColor(R.color.colorPrimary)
        val inactiveColor = getColor(R.color.colorNavUnselected)

        if (selectedTab == 0) {
            binding.tabQuestionSheet.setTextColor(primaryColor)
            binding.tabAnswerSheet.setTextColor(inactiveColor)
            binding.tabIndicator.post {
                val halfWidth = binding.tabIndicator.parent.let { (it as View).width / 2 }
                binding.tabIndicator.layoutParams.width = halfWidth
                binding.tabIndicator.translationX = 0f
                binding.tabIndicator.requestLayout()
            }
        } else {
            binding.tabQuestionSheet.setTextColor(inactiveColor)
            binding.tabAnswerSheet.setTextColor(primaryColor)
            binding.tabIndicator.post {
                val halfWidth = binding.tabIndicator.parent.let { (it as View).width / 2 }
                binding.tabIndicator.layoutParams.width = halfWidth
                binding.tabIndicator.translationX = halfWidth.toFloat()
                binding.tabIndicator.requestLayout()
            }
        }
    }

    companion object {
        const val EXTRA_AI_QUESTIONS = "extra_ai_questions"
    }
}
