package com.glassprint.scanner.app.presentation.quizzes.ui.fragments

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.FragmentQuizzesBinding
import com.glassprint.scanner.app.presentation.quizzes.helpers.DailyLimitManager
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion
import com.glassprint.scanner.app.presentation.quizzes.ui.activities.ViewQuizActivity
import com.glassprint.scanner.app.presentation.quizzes.viewModels.QuizzesViewModel
import com.google.android.material.chip.Chip

class QuizzesFragment : Fragment() {

    private val viewModel: QuizzesViewModel by activityViewModels()

    private var _binding: FragmentQuizzesBinding? = null
    private val binding get() = _binding!!

    private var pendingRetryCategories: List<String>? = null
    private var pendingRetryCount: Int = 10

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentQuizzesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupPredefinedChips()
        setupCustomTopicInput()
        setupCountSelector()
        setupActionButtons()
        observeViewModel()

        binding.quizeProMCV.setOnClickListener {
        }
    }

    // ── Predefined chips ──────────────────────────────────────────────────────

    private fun setupPredefinedChips() {
        val chipCategoryMap = mapOf(
            binding.chipGeneral to "General Knowledge",
            binding.chipScience to "Science",
            binding.chipHistory to "History",
            binding.chipGeography to "Geography",
            binding.chipTechnology to "Technology",
            binding.chipLiterature to "Literature",
            binding.chipFood to "Food and Drink",
            binding.chipTv to "TV Shows",
            binding.chipMovies to "Movies",
            binding.chipMusic to "Music",
            binding.chipSports to "Sports",
            binding.chipPopCulture to "Pop Culture",
            binding.chipTravel to "Travel",
            binding.chipMath to "Mathematics",
            binding.chipAnimals to "Animals"
        )
        chipCategoryMap.forEach { (chip, category) ->
            chip.isChecked = viewModel.selectedCategories.value?.contains(category) == true
            chip.setOnCheckedChangeListener { _, _ -> viewModel.toggleCategory(category) }
        }
    }

    // ── Custom topic input ────────────────────────────────────────────────────

    private fun setupCustomTopicInput() {
        binding.btnAddTopic.setOnClickListener { addCustomTopicFromInput() }

        binding.etCustomTopic.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addCustomTopicFromInput()
                true
            } else false
        }

        viewModel.customTopics.observe(viewLifecycleOwner) { topics ->
            rebuildCustomChips(topics)
        }
    }

    private fun addCustomTopicFromInput() {
        val text = binding.etCustomTopic.text?.toString()?.trim() ?: return
        if (text.isEmpty()) {
            binding.tilCustomTopic.error = getString(R.string.custom_topic_empty_error)
            return
        }
        binding.tilCustomTopic.error = null
        viewModel.addCustomTopic(text)
        binding.etCustomTopic.setText("")
        hideKeyboard()
    }

    private fun rebuildCustomChips(topics: List<String>) {
        binding.chipGroupCustom.removeAllViews()
        topics.forEach { topic ->
            val chip = Chip(requireContext()).apply {
                text = topic
                isCheckable = false
                isCloseIconVisible = true
                chipBackgroundColor = ContextCompat.getColorStateList(context, R.color.colorPrimaryDark)
                setTextColor(ContextCompat.getColor(context, R.color.white))
                closeIconTint = ContextCompat.getColorStateList(context, R.color.white)
                setOnCloseIconClickListener { viewModel.removeCustomTopic(topic) }
            }
            binding.chipGroupCustom.addView(chip)
        }
    }

    private fun hideKeyboard() {
        val imm = requireContext().getSystemService(InputMethodManager::class.java)
        imm.hideSoftInputFromWindow(binding.etCustomTopic.windowToken, 0)
    }

    // ── Count selector ────────────────────────────────────────────────────────

    private fun setupCountSelector() {
        viewModel.questionCount.observe(viewLifecycleOwner) { count ->
            binding.tvQuestionCount.text = count.toString()
        }
        binding.btnDecrease.setOnClickListener {
            viewModel.setCount((viewModel.questionCount.value ?: 10) - 1)
        }
        binding.btnIncrease.setOnClickListener {
            viewModel.setCount((viewModel.questionCount.value ?: 10) + 1)
        }
    }

    // ── Action buttons ────────────────────────────────────────────────────────

    private fun setupActionButtons() {
        binding.btnCreateQuiz.setOnClickListener {

            moveUser()
        }

        binding.btnGenerateAi.setOnClickListener {
            generateAiQuestions()
        }
    }

    private fun selectedTopics(): List<String> =
        viewModel.selectedCategories.value?.toList() ?: emptyList()

    // ── ViewModel observers ───────────────────────────────────────────────────

    private fun observeViewModel() {
        viewModel.remainingGenerations.observe(viewLifecycleOwner) { remaining ->
            updateRemainingCountUi(remaining)
        }

        viewModel.aiGenerationState.observe(viewLifecycleOwner) { state ->
            when (state) {
                is QuizzesViewModel.AiGenerationState.Idle -> {
                    binding.layoutAiLoading.visibility = View.GONE
                    binding.btnGenerateAi.isEnabled =
                        (viewModel.remainingGenerations.value ?: 0) > 0
                }
                is QuizzesViewModel.AiGenerationState.Loading -> {
                    binding.layoutAiLoading.visibility = View.VISIBLE
                    binding.btnGenerateAi.isEnabled = false
                }
                is QuizzesViewModel.AiGenerationState.Success -> {
                    binding.layoutAiLoading.visibility = View.GONE
                    openViewQuizWithAiQuestions(state.questions)
                    viewModel.resetAiState()
                }
                is QuizzesViewModel.AiGenerationState.Error -> {
                    binding.layoutAiLoading.visibility = View.GONE
                    showAiErrorDialog(state.message)
                    viewModel.resetAiState()
                }
                is QuizzesViewModel.AiGenerationState.LimitExceeded -> {
                    binding.layoutAiLoading.visibility = View.GONE
                    showLimitExceededDialog(state.used, state.max)
                    viewModel.resetAiState()
                }
            }
        }
    }
    private fun generateAiQuestions() {
        val categories = selectedTopics()
        if (categories.isEmpty()) {
            showTopicRequiredHint(); return
        }
        val count = viewModel.questionCount.value ?: 10
        pendingRetryCategories = categories
        pendingRetryCount = count
        viewModel.generateAiQuiz(categories, count)
    }

    private fun moveUser() {

        val categories = selectedTopics()
        if (categories.isEmpty()) {
            showTopicRequiredHint()
            return
        }
        val count = viewModel.questionCount.value ?: 10
        startActivity(Intent(requireContext(), ViewQuizActivity::class.java).apply {
            putStringArrayListExtra("categories", ArrayList(categories))
            putExtra("count", count)
        })
    }

    private fun updateRemainingCountUi(remaining: Int) {
        val max = DailyLimitManager.MAX_DAILY_LIMIT
        binding.tvAiRemaining.text = getString(R.string.ai_remaining_count, remaining, max)
        val color = when {
            remaining == 0 -> ContextCompat.getColor(requireContext(), R.color.colorError)
            remaining == 1 -> ContextCompat.getColor(requireContext(), R.color.colorWarning)
            else -> ContextCompat.getColor(requireContext(), R.color.colorSuccess)
        }
        binding.tvAiRemaining.setTextColor(color)
        binding.btnGenerateAi.isEnabled = remaining > 0
    }

    private fun showTopicRequiredHint() {
        binding.tvAiRemaining.text = getString(R.string.please_select_topic)
        binding.tvAiRemaining.setTextColor(
            ContextCompat.getColor(requireContext(), R.color.colorError)
        )
    }

    // ── Dialogs ───────────────────────────────────────────────────────────────

    private fun showLimitExceededDialog(used: Int, max: Int) {
        val dialog = Dialog(requireContext())
        dialog.setContentView(R.layout.dialog_ai_limit_exceeded)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        dialog.setCancelable(true)

        val dots = listOf(
            dialog.findViewById<View>(R.id.dot1),
            dialog.findViewById<View>(R.id.dot2),
            dialog.findViewById<View>(R.id.dot3)
        )
        dots.forEachIndexed { index, dot ->
            dot.setBackgroundResource(
                if (index < used) R.drawable.bg_dot_used else R.drawable.bg_dot_available
            )
        }
        dialog.findViewById<TextView>(R.id.tv_usage_count).text =
            getString(R.string.limit_dialog_usage, used, max)
        dialog.findViewById<Button>(R.id.btn_got_it).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showAiErrorDialog(errorMessage: String) {
        val dialog = Dialog(requireContext())
        dialog.setContentView(R.layout.dialog_ai_error)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setLayout(
            (resources.displayMetrics.widthPixels * 0.88).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        dialog.setCancelable(true)

        val friendlyMessage = getString(
            when {
                errorMessage.contains("429") || errorMessage.contains("quota") -> R.string.err_ai_rate
                errorMessage.contains("timeout", ignoreCase = true) ||
                    errorMessage.contains("SocketTimeout") -> R.string.err_timeout
                errorMessage.contains("Unable to resolve") ||
                    errorMessage.contains("UnknownHost") -> R.string.err_network
                else -> R.string.err_ai_generation
            }
        )

        dialog.findViewById<TextView>(R.id.tv_error_message).text = friendlyMessage
        dialog.findViewById<Button>(R.id.btn_try_again).setOnClickListener {
            dialog.dismiss()
            pendingRetryCategories?.let { cats ->
                viewModel.generateAiQuiz(cats, pendingRetryCount)
            }
        }
        dialog.findViewById<Button>(R.id.btn_cancel_error).setOnClickListener {
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun openViewQuizWithAiQuestions(questions: List<QuizQuestion>) {
        startActivity(Intent(requireContext(), ViewQuizActivity::class.java).apply {
            putExtra(ViewQuizActivity.EXTRA_AI_QUESTIONS, ArrayList(questions))
        })
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
