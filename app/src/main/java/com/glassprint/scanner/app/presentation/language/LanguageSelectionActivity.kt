package com.glassprint.scanner.app.presentation.language

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.databinding.ActivityLanguageSelectionBinding
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.presentation.onboarding.OnboardingActivity
import com.glassprint.scanner.app.util.LocaleHelper

class LanguageSelectionActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLanguageSelectionBinding
    private var selectedCode = "en"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLanguageSelectionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val adapter = LanguageAdapter { lang ->
            selectedCode = lang.code
        }
        adapter.setSelected(selectedCode)

        binding.rvLanguages.layoutManager = LinearLayoutManager(this)
        binding.rvLanguages.adapter = adapter

        binding.btnContinue.setOnClickListener {
            LocaleHelper.apply(this, selectedCode)
            val next = if (OnboardingActivity.isDone(this)) MainActivity::class.java else OnboardingActivity::class.java
            startActivity(Intent(this, next))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
            finish()
        }

        playEntranceAnimation()
    }

    private fun playEntranceAnimation() {
        // root -> [ScrollView -> [hero, card], button row]
        val content = (binding.root.getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup
        val hero = content.getChildAt(0)        // the hero LinearLayout
        val card = content.getChildAt(1)        // the CardView
        val btn  = binding.root.getChildAt(1)   // the button LinearLayout

        listOf(hero, card, btn).forEach { it.alpha = 0f }
        hero.translationY = -30f
        card.translationY = 60f
        btn.translationY = 40f

        val heroIn = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(hero, View.ALPHA, 0f, 1f).setDuration(500),
                ObjectAnimator.ofFloat(hero, View.TRANSLATION_Y, -30f, 0f).setDuration(500)
            )
            interpolator = DecelerateInterpolator(2f)
        }
        val cardIn = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f).setDuration(450),
                ObjectAnimator.ofFloat(card, View.TRANSLATION_Y, 60f, 0f).setDuration(450)
            )
            interpolator = OvershootInterpolator(1f)
        }
        val btnIn = AnimatorSet().apply {
            playTogether(
                ObjectAnimator.ofFloat(btn, View.ALPHA, 0f, 1f).setDuration(350),
                ObjectAnimator.ofFloat(btn, View.TRANSLATION_Y, 40f, 0f).setDuration(350)
            )
            interpolator = DecelerateInterpolator()
        }

        AnimatorSet().apply {
            playSequentially(heroIn, cardIn, btnIn)
            start()
        }
    }
}
