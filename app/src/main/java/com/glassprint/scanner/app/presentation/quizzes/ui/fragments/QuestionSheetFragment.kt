package com.glassprint.scanner.app.presentation.quizzes.ui.fragments

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.databinding.FragmentQuestionSheetBinding
import com.glassprint.scanner.app.presentation.quizzes.ui.adapters.QuizQuestionAdapter
import com.glassprint.scanner.app.presentation.quizzes.viewModels.QuizViewModel

class QuestionSheetFragment : Fragment() {

    private val quizViewModel: QuizViewModel by activityViewModels()

    private var _binding: FragmentQuestionSheetBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentQuestionSheetBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.rvQuestions.layoutManager = LinearLayoutManager(requireContext())

        quizViewModel.questions.observe(viewLifecycleOwner) { questions ->
            if (questions.isNullOrEmpty()) {
                binding.rvQuestions.visibility = View.GONE
                binding.tvEmpty.visibility = View.VISIBLE
            } else {
                binding.rvQuestions.visibility = View.VISIBLE
                binding.tvEmpty.visibility = View.GONE
                binding.rvQuestions.adapter = QuizQuestionAdapter(questions, showAnswers = false)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
