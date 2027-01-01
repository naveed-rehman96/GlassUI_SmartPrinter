package com.glassprint.scanner.app.presentation.aidoc

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.NativeKeys
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.data.remote.OpenAiRetrofitClient
import com.glassprint.scanner.app.data.remote.model.OpenAiRequest
import com.glassprint.scanner.app.databinding.ActivityAiDocumentBinding
import com.glassprint.scanner.app.util.showSavePdfDialog
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AiDocumentActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_DOC_TYPE = "extra_doc_type"

        fun createIntent(context: Context, type: AiDocumentType): Intent =
            Intent(context, AiDocumentActivity::class.java)
                .putExtra(EXTRA_DOC_TYPE, type.name)
    }

    private lateinit var binding: ActivityAiDocumentBinding
    private lateinit var docType: AiDocumentType
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private var generatedText: String? = null

    private val isLetterType get() = docType == AiDocumentType.COVER_LETTER
            || docType == AiDocumentType.APPLICATION
            || docType == AiDocumentType.BUSINESS_LETTER

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAiDocumentBinding.inflate(layoutInflater)
        setContentView(binding.root)

        docType = AiDocumentType.valueOf(
            intent.getStringExtra(EXTRA_DOC_TYPE) ?: AiDocumentType.COVER_LETTER.name
        )

        binding.tvDocTypeTitle.text = getString(docType.labelRes)
        applyLabelHints()
        applyFromToVisibility()

        binding.btnBack.setOnClickListener {
            finish()

        }
        binding.btnGenerate.setOnClickListener {
            generateDocument()
        }
        binding.btnSavePdf.text = "Export"
        binding.btnSavePdf.setOnClickListener { saveAsPdf() }
    }

    private fun applyFromToVisibility() {
        val show = if (isLetterType) View.VISIBLE else View.GONE
        binding.tvFromSectionHeader.visibility = show
        binding.groupFromExtra.visibility = show
        binding.groupToSection.visibility = show
        binding.groupToAddress.visibility = show

        if (isLetterType) {
            val today = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(Date())
            binding.etDate.setText(today)
        }
    }

    private fun applyLabelHints() {
        when (docType) {
            AiDocumentType.COVER_LETTER, AiDocumentType.APPLICATION -> {
                binding.tvPositionLabel.text = getString(R.string.aidoc_label_target_role)
                binding.tvCompanyLabel.text = getString(R.string.aidoc_label_company_name)
            }
            AiDocumentType.RESUME -> {
                binding.tvPositionLabel.text = getString(R.string.aidoc_label_target_role)
                binding.tvCompanyLabel.text = getString(R.string.aidoc_label_industry_company)
            }
            AiDocumentType.BUSINESS_LETTER -> {
                binding.tvPositionLabel.text = getString(R.string.aidoc_label_subject_purpose)
                binding.tvCompanyLabel.text = getString(R.string.aidoc_label_company_name)
            }
            AiDocumentType.THANK_YOU -> {
                binding.tvPositionLabel.text = getString(R.string.aidoc_label_position_interviewed)
                binding.tvCompanyLabel.text = getString(R.string.aidoc_label_company_interviewer)
            }
        }
    }

    private fun buildPrompt(
        name: String, position: String, company: String, details: String,
        toName: String
    ): String {
        val salutation = toName.ifBlank { "Hiring Manager" }
        val extra = if (details.isNotBlank()) " Additional context: $details" else ""

        return when (docType) {
            AiDocumentType.COVER_LETTER ->
                "Write the body of a professional cover letter from $name applying for the " +
                "$position position at $company. Address it to $salutation. " +
                "Start with 'Dear $salutation,' and end with 'Sincerely,\\n$name'. " +
                "Do NOT include address blocks or date — those are formatted separately. " +
                "Write 3–4 focused paragraphs.$extra"

            AiDocumentType.APPLICATION ->
                "Write the body of a formal job application letter from $name for the " +
                "$position position at $company. Address it to $salutation. " +
                "Start with 'Dear $salutation,' and end with 'Yours faithfully,\\n$name'. " +
                "Do NOT include address blocks or date — those are formatted separately. " +
                "Keep it concise and formal.$extra"

            AiDocumentType.RESUME ->
                "Create a well-structured professional resume for $name targeting a $position " +
                "role at $company. Include sections: Summary, Skills, Experience, Education.$extra"

            AiDocumentType.BUSINESS_LETTER ->
                "Write the body of a professional business letter from $name to $company " +
                "regarding: $position. Address it to $salutation. " +
                "Start with 'Dear $salutation,' and end with 'Regards,\\n$name'. " +
                "Do NOT include address blocks or date — those are formatted separately.$extra"

            AiDocumentType.THANK_YOU ->
                "Write a sincere professional thank you letter from $name to $company after " +
                "interviewing for the $position position.$extra"
        }
    }

    private fun generateDocument() {
        val name = binding.etName.text.toString().trim()
        val position = binding.etPosition.text.toString().trim()
        val company = binding.etCompany.text.toString().trim()
        val details = binding.etDetails.text.toString().trim()
        val toName = if (isLetterType) binding.etToName.text.toString().trim() else ""

        if (name.isBlank()) {
            binding.etName.error = getString(R.string.aidoc_error_enter_name)
            return
        }
        if (position.isBlank()) {
            binding.etPosition.error = getString(R.string.aidoc_error_required)
            return
        }

        showProgress(true)
        hideResult()

        val prompt = buildPrompt(name, position, company, details, toName)

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    Log.d("AiDocumentActivity", "Prompt: $prompt")
                    val request = OpenAiRequest(
                        model = "gpt-4o",
                        messages = listOf(
                            OpenAiRequest.Message(
                                role = "system",
                                content = "You are a professional document writer. Write clear, concise, polished documents."
                            ),
                            OpenAiRequest.Message(role = "user", content = prompt)
                        ),
                        maxTokens = 1200,
                        temperature = 0.7
                    )
                    
                    val response = OpenAiRetrofitClient.apiService.generateCompletion(
                        authorization = "Bearer ${NativeKeys.getOpenAiKey()}",
                        request = request
                    )
                    
                    Log.d("AiDocumentActivity", "Response choices: ${response.choices.size}")
                    
                    response.choices.firstOrNull()?.message?.content
                        ?: throw Exception("Empty response from AI")
                }
            }

            showProgress(false)

            result.fold(
                onSuccess = { text ->
                    generatedText = text.trim()
                    showResult(generatedText!!)
                },
                onFailure = { err ->
                    UiFeedback.show(this@AiDocumentActivity, err.toUserMessage(this@AiDocumentActivity), FeedbackKind.ERROR, long = true)
                }
            )
        }
    }

    private fun saveAsPdf() {
        val text = generatedText ?: return
        showProgress(true)
        binding.tvProgressLabel.text = getString(R.string.aidoc_progress_building_pdf)

        val header = if (isLetterType) {
            LetterHeader(
                fromName = binding.etName.text.toString().trim(),
                fromAddress = binding.etFromAddress.text.toString().trim(),
                fromPhone = binding.etFromPhone.text.toString().trim(),
                date = binding.etDate.text.toString().trim(),
                toName = binding.etToName.text.toString().trim(),
                toCompany = binding.etCompany.text.toString().trim(),
                toAddress = binding.etToAddress.text.toString().trim()
            )
        } else null

        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    AiDocumentPdfGenerator.generate(
                        context = this@AiDocumentActivity,
                        title = getString(docType.labelRes),
                        content = text,
                        header = header
                    )
                }.getOrNull()
            }

            showProgress(false)
            binding.tvProgressLabel.text = getString(R.string.aidoc_progress_generating)

            if (file != null) {
                startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@AiDocumentActivity, file, getString(docType.labelRes)))
            } else {
                UiFeedback.show(this@AiDocumentActivity, getString(R.string.pdf_generation_failed), FeedbackKind.ERROR)
            }
        }
    }

    private fun showProgress(visible: Boolean) {
        binding.layoutProgress.visibility = if (visible) View.VISIBLE else View.GONE
        binding.btnGenerate.isEnabled = !visible
        binding.btnSavePdf.isEnabled = !visible
    }

    private fun showResult(text: String) {
        binding.tvResult.setText(text)
        binding.dividerResult.visibility = View.VISIBLE
        binding.tvResultLabel.visibility = View.VISIBLE
        binding.tvResult.visibility = View.VISIBLE
        binding.btnSavePdf.visibility = View.VISIBLE
        binding.scrollContent.post {
            binding.scrollContent.smoothScrollTo(0, binding.dividerResult.top)
        }
    }

    private fun hideResult() {
        binding.dividerResult.visibility = View.GONE
        binding.tvResultLabel.visibility = View.GONE
        binding.tvResult.visibility = View.GONE
        binding.btnSavePdf.visibility = View.GONE
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
