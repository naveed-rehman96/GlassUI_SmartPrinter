package com.glassprint.scanner.app.presentation.splash

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.widget.TextViewCompat
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivitySplashBinding
import com.glassprint.scanner.app.presentation.language.LanguageSelectionActivity
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.util.LocaleHelper
import kotlin.math.exp


class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val handler = Handler(Looper.getMainLooper())
    private var hasNavigated = false

    /** Safety net: the splash never stays longer than this. */
    private val maxWaitMs = 15000L

    // Progress follows the real start-up steps: it creeps towards [progressCap] while a step is
    // running, and only reaches 100% once everything is done.
    private var progressFloor = 0.05f
    private var progressCap = 0.35f
    private var stepStartedAt = 0f
    private var shownProgress = 0f
    private var lastFrameAt = 0f

    // Reusable objects for zero-allocation title shimmer
    private var titleShimmerShader: LinearGradient? = null
    private var titleShimmerWidth = 0
    private val titleShimmerMatrix = Matrix()
    private var titleShimmerActive = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val systemSplash = installSplashScreen()
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.tvVersion.text = getString(R.string.splash_version, BuildConfig.VERSION_NAME)
        setupScene()
        systemSplash.setKeepOnScreenCondition { !binding.splashScene.ready }

        startStep(0.4f, 0.9f)
        handler.postDelayed({ jumpToMainScreen() }, maxWaitMs)
        leaveOncePrinted()
    }

    /** Moves on when the first page is printed. */
    private fun leaveOncePrinted() {
        val scene = binding.splashScene
        val left = if (scene.animated) SplashTimeline.PRINT_END - scene.elapsed else 0f
        if (left <= 0f) finishStepAndLeave()
        else handler.postDelayed({ leaveOncePrinted() }, left.toLong().coerceAtLeast(16L))
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---- animation (everything is driven by the scene's single clock) --------------------------

    private fun setupScene() {
        val chips = listOf(binding.chipPrint, binding.chipScan, binding.chipPdf)
        val rising = listOf(
            binding.tvTitle,
            binding.llSubtitle,
            binding.tvDescription
        ) + chips + listOf(
            binding.flProgressContainer,
            binding.tvVersion
        )
        val density = resources.displayMetrics.density
        chips.forEach {
            it.background = GradientDrawable().apply { cornerRadius = 20 * density }
        }
        binding.printerArea.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            binding.splashScene.setPrinterBounds(
                v.left.toFloat(), v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat()
            )
        }

        val animated = binding.splashScene.animated
        if (!animated) {
            binding.viewProgressShimmer.visibility = View.GONE
        }

        binding.splashScene.onFrame = { elapsed, loopTime ->
            // 1. Top glassmorphic wireless status badge + live pulsing dot
            val badgeP = SplashTimeline.topBadgeIn(elapsed)
            binding.llWirelessBadge.alpha = badgeP
            binding.llWirelessBadge.translationY = -(1f - badgeP) * TOP_DROP_DP * density
            val dotPulse = if (animated) SplashTimeline.liveDotPulse(elapsed) else 1f
            binding.viewLiveDot.alpha = 0.55f + 0.45f * dotPulse
            val dotScale = 0.85f + 0.30f * dotPulse
            binding.viewLiveDot.scaleX = dotScale
            binding.viewLiveDot.scaleY = dotScale

            // 2. Staggered rise-and-fade entrance for typography, chips, progress shell & version
            for (i in rising.indices) {
                val p = SplashTimeline.textIn(elapsed, i)
                val v = rising[i]
                v.alpha = p
                v.translationY = (1f - p) * RISE_DP * density
            }
            val titleP = SplashTimeline.textIn(elapsed, 0)
            val titleScale = 0.94f + 0.06f * titleP
            binding.tvTitle.scaleX = titleScale
            binding.tvTitle.scaleY = titleScale

            // 3. Symmetrically expanding cyan gradient hairlines flanking "& Scanner"
            val divP = SplashTimeline.dividerExpand(elapsed)
            binding.viewDividerStart.scaleX = divP
            binding.viewDividerStart.alpha = divP
            binding.viewDividerEnd.scaleX = divP
            binding.viewDividerEnd.alpha = divP

            // 4. Periodic metallic-cyan light sheen across "Glass Print"
            if (animated) updateTitleShimmer(elapsed)

            // 5. Synchronized glassmorphic feature chips (fill, border, icon tint, text & scale pop)
            for (i in chips.indices) light(chips[i], SplashTimeline.chip(loopTime, i), density)

            // 6. Real-step progress indicator + gliding light sheen
            showProgress(elapsed)
            if (animated) updateProgressShimmer(elapsed)
        }
    }

    private fun updateTitleShimmer(elapsed: Float) {
        val title = binding.tvTitle
        val w = title.width
        if (w <= 0) return

        val sweep = SplashTimeline.titleShimmer(elapsed)
        if (sweep < 0f) {
            if (titleShimmerActive) {
                title.paint.shader = null
                title.invalidate()
                titleShimmerActive = false
            }
            return
        }

        if (titleShimmerShader == null || titleShimmerWidth != w) {
            titleShimmerWidth = w
            val band = w * 0.42f
            titleShimmerShader = LinearGradient(
                -band, 0f, band, 0f,
                intArrayOf(0xFFFFFFFF.toInt(), 0xFF7DE8FF.toInt(), 0xFFFFFFFF.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        val travel = w * 1.9f
        titleShimmerMatrix.setTranslate(-w * 0.45f + travel * sweep, 0f)
        titleShimmerShader?.setLocalMatrix(titleShimmerMatrix)
        title.paint.shader = titleShimmerShader
        title.invalidate()
        titleShimmerActive = true
    }

    private fun updateProgressShimmer(elapsed: Float) {
        val containerW = binding.flProgressContainer.width
        val shimmerW = binding.viewProgressShimmer.width
        if (containerW <= 0 || shimmerW <= 0) return
        val p = SplashTimeline.progressShimmer(elapsed)
        binding.viewProgressShimmer.translationX = -shimmerW + (containerW + shimmerW) * p
    }

    /**
     * Blends fill, border, text color, icon tint, elevation and tactile pop scale together.
     * The text & icon cross over quickly while the pill fill is still dark enough for high contrast.
     */
    private fun light(chip: TextView, lit: Float, density: Float) {
        if (chip.tag == lit) return
        chip.tag = lit
        (chip.background as GradientDrawable).apply {
            setColor(ColorUtils.blendARGB(CHIP_OFF, CHIP_ON, lit))
            setStroke(density.toInt().coerceAtLeast(1), ColorUtils.blendARGB(CHIP_BORDER, CHIP_ON, lit))
        }
        val contentColor = ColorUtils.blendARGB(
            CHIP_TEXT_OFF,
            CHIP_TEXT_ON,
            SplashTimeline.part(lit, 0.28f, 0.45f)
        )
        chip.setTextColor(contentColor)
        TextViewCompat.setCompoundDrawableTintList(chip, ColorStateList.valueOf(contentColor))
        chip.translationZ = 6 * density * lit
        val scale = 1f + 0.065f * lit
        chip.scaleX = scale
        chip.scaleY = scale
    }

    private fun startStep(floor: Float, cap: Float) {
        progressFloor = floor
        progressCap = cap
        stepStartedAt = binding.splashScene.elapsed
        if (!binding.splashScene.animated) showProgress(stepStartedAt)
    }

    private fun showProgress(elapsed: Float) {
        val inStep = 1f - exp(-(elapsed - stepStartedAt) / STEP_PACE_MS)
        val target = progressFloor + (progressCap - progressFloor) * inStep
        shownProgress = if (!binding.splashScene.animated) target else {
            val catchUp = 1f - exp(-(elapsed - lastFrameAt).coerceAtLeast(0f) / 140f)
            maxOf(shownProgress, shownProgress + (target - shownProgress) * catchUp)
        }
        lastFrameAt = elapsed
        binding.progressBar.progress = (shownProgress * 1000).toInt()
    }

    /** Start-up is done: lets a step that is about to end finish first, but never waits long. */
    private fun finishStepAndLeave() {
        if (hasNavigated) return
        startStep(1f, 1f)
        val scene = binding.splashScene
        val wait = if (scene.animated) SplashTimeline.untilRest(scene.loopTime, MAX_FINISH_MS) else 0f
        handler.postDelayed({ jumpToMainScreen() }, wait.toLong())
    }

    private fun jumpToMainScreen() {
        if (hasNavigated || isFinishing || isDestroyed) return
        hasNavigated = true
        handler.removeCallbacksAndMessages(null)
        binding.progressBar.progress = 1000

        val next = if (LocaleHelper.isFirstTime(this)) {
            Intent(this, LanguageSelectionActivity::class.java)
        } else {
            Intent(this, MainActivity::class.java)
        }
        startActivity(next)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private companion object {
        const val RISE_DP = 26f
        const val TOP_DROP_DP = 16f
        const val STEP_PACE_MS = 3500f
        const val MAX_FINISH_MS = 400f
        const val CHIP_ON = 0xFFFFFFFF.toInt()
        const val CHIP_OFF = 0x1EFFFFFF
        const val CHIP_BORDER = 0x4D7DE8FF
        const val CHIP_TEXT_ON = 0xFF0D47A1.toInt()
        const val CHIP_TEXT_OFF = 0xD9FFFFFF.toInt()
    }
}
