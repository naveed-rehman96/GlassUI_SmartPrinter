package com.glassprint.scanner.app.presentation.quizzes.ui.activities

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityQuizPreviewBinding
import com.glassprint.scanner.app.util.showSavePdfDialog
import com.glassprint.scanner.app.presentation.quizzes.helpers.QuizHtmlGenerator
import com.glassprint.scanner.app.presentation.quizzes.helpers.QuizPdfGenerator
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class QuizPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQuizPreviewBinding

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQuizPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        @Suppress("UNCHECKED_CAST")
        val questions = (intent.getSerializableExtra(EXTRA_QUESTIONS) as? ArrayList<QuizQuestion>)
            ?: arrayListOf()
        val includeAnswers = intent.getBooleanExtra(EXTRA_INCLUDE_ANSWERS, false)

        val sheetLabel = if (includeAnswers) getString(R.string.answer_sheet) else getString(R.string.question_sheet)
        binding.tvSheetType.text = sheetLabel
        binding.tvQuestionCount.text = getString(R.string.question_count, questions.size)

        binding.wvPreview.settings.apply {
            javaScriptEnabled = false
            loadWithOverviewMode = true
            useWideViewPort = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        binding.wvPreview.loadDataWithBaseURL(
            null,
            QuizHtmlGenerator.generateHtml(questions, includeAnswers),
            "text/html", "UTF-8", null
        )

        binding.btnGeneratePdf.setOnClickListener {
            if (questions.isEmpty()) return@setOnClickListener
            binding.progressPdf.visibility = View.VISIBLE
            binding.btnGeneratePdf.isEnabled = false

            CoroutineScope(Dispatchers.IO).launch {
                val pdfFile = try {
                    QuizPdfGenerator.generateFile(this@QuizPreviewActivity, questions, includeAnswers)
                } catch (e: Exception) {
                    null
                }
                withContext(Dispatchers.Main) {
                    binding.progressPdf.visibility = View.GONE
                    binding.btnGeneratePdf.isEnabled = true
                    if (pdfFile != null) {
                        openPdfPreview(pdfFile, includeAnswers)
                    } else {
                        UiFeedback.show(this@QuizPreviewActivity, getString(R.string.pdf_generation_failed), FeedbackKind.ERROR)
                    }
                }
            }
        }
    }

    private fun openPdfPreview(file: File, includeAnswers: Boolean) {
        val jobName = if (includeAnswers) getString(R.string.answer_sheet) else getString(R.string.question_sheet)
        showSavePdfDialog(file, jobName)
    }

    companion object {
        const val EXTRA_QUESTIONS = "questions"
        const val EXTRA_INCLUDE_ANSWERS = "include_answers"

        fun createIntent(source: Context, questions: List<QuizQuestion>, includeAnswers: Boolean): Intent =
            Intent(source, QuizPreviewActivity::class.java).apply {
                putExtra(EXTRA_QUESTIONS, ArrayList(questions))
                putExtra(EXTRA_INCLUDE_ANSWERS, includeAnswers)
            }
    }
}
