package com.glassprint.scanner.app.presentation.quizzes.ui.activities

import android.content.res.ColorStateList
import android.os.Bundle
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityQuizzesBinding
import com.glassprint.scanner.app.presentation.quizzes.helpers.DailyLimitManager
import com.glassprint.scanner.app.presentation.quizzes.ui.fragments.QuizzesFragment
import com.glassprint.scanner.app.presentation.quizzes.viewModels.QuizzesViewModel

class QuizzesActivity : AppCompatActivity() {

    private val viewModel: QuizzesViewModel by viewModels()
    private lateinit var binding: ActivityQuizzesBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQuizzesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.quizzes_fragment_container, QuizzesFragment())
                .commit()
        }

        viewModel.remainingGenerations.observe(this) { remaining ->
            val max = DailyLimitManager.MAX_DAILY_LIMIT
            binding.tvAiLimit.text = getString(R.string.ai_limit_display, remaining, max)
            val color = when {
                remaining == 0 -> getColor(R.color.fbError)
                remaining == 1 -> getColor(R.color.fbWarning)
                else -> getColor(R.color.colorPrimaryDark)
            }
            binding.badgeAiLimit.backgroundTintList = ColorStateList.valueOf(color)
        }
    }
}
