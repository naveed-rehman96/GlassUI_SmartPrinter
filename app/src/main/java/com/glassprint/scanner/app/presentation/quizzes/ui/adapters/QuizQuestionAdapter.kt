package com.glassprint.scanner.app.presentation.quizzes.ui.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemQuizQuestionBinding
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion

class QuizQuestionAdapter(
    private val questions: List<QuizQuestion>,
    private val showAnswers: Boolean
) : RecyclerView.Adapter<QuizQuestionAdapter.QuestionVH>() {

    inner class QuestionVH(private val binding: ItemQuizQuestionBinding) : RecyclerView.ViewHolder(binding.root) {
        val tvNumber: TextView = binding.tvQuestionNumber
        val tvCategory: TextView = binding.tvQuestionCategory
        val tvQuestion: TextView = binding.tvQuestionText
        val optionLabels: List<TextView> = listOf(
            binding.tvOptionALabel, binding.tvOptionBLabel,
            binding.tvOptionCLabel, binding.tvOptionDLabel
        )
        val optionTexts: List<TextView> = listOf(
            binding.tvOptionAText, binding.tvOptionBText,
            binding.tvOptionCText, binding.tvOptionDText
        )
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): QuestionVH {
        val binding = ItemQuizQuestionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return QuestionVH(binding)
    }

    override fun onBindViewHolder(holder: QuestionVH, position: Int) {
        val question = questions[position]
        holder.tvNumber.text = holder.itemView.context.getString(R.string.question_number, question.id)
        holder.tvCategory.text = question.category
        holder.tvQuestion.text = question.question

        val labels = listOf("A", "B", "C", "D")
        question.options.forEachIndexed { index, optionText ->
            holder.optionLabels[index].text = labels[index]
            holder.optionTexts[index].text = optionText

            if (showAnswers && index == question.correctAnswerIndex) {
                holder.optionLabels[index].setBackgroundResource(R.drawable.glass_accent_circle)
                holder.optionLabels[index].setTextColor(
                    holder.itemView.context.getColor(R.color.white)
                )
            } else {
                holder.optionLabels[index].setBackgroundResource(R.drawable.glass_icon_button)
                holder.optionLabels[index].setTextColor(
                    holder.itemView.context.getColor(R.color.colorTextSecondary)
                )
            }
        }
    }

    override fun getItemCount() = questions.size
}