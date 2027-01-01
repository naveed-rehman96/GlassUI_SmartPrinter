package com.glassprint.scanner.app.presentation.onboarding

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.glassprint.scanner.app.App
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityOnboardingBinding
import com.glassprint.scanner.app.databinding.ItemOnboardingPageBinding
import com.glassprint.scanner.app.presentation.main.MainActivity
import kotlin.math.abs

/** Three short, skippable intro screens shown once, right after the language is chosen. */
class OnboardingActivity : AppCompatActivity() {

    private data class Chip(@DrawableRes val icon: Int, @StringRes val text: Int)

    private data class Page(
        @DrawableRes val icon: Int,
        @StringRes val title: Int,
        @StringRes val desc: Int,
        @StringRes val badge: Int,
        val badgeGravity: Int,
        val chips: List<Chip>,
        /** true = chips sit under the illustration (page 1), false = under the text */
        val chipsOnTop: Boolean
    )

    // Swap the chip/hero icons for your own drawables any time.
    private val pages = listOf(
        Page(
            R.drawable.ic_ob_scan, R.string.onboarding_1_title, R.string.onboarding_1_desc,
            R.string.onboarding_badge_1, Gravity.BOTTOM or Gravity.END,
            listOf(
                Chip(R.drawable.ic_flash, R.string.onboarding_chip_auto_edge),
                Chip(R.drawable.ic_ocr_scan, R.string.onboarding_chip_ocr)
            ), true
        ),
        Page(
            R.drawable.ic_set_printer, R.string.onboarding_2_title, R.string.onboarding_2_desc,
            R.string.onboarding_badge_2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            listOf(
                Chip(R.drawable.ic_scan, R.string.onboarding_chip_discovery),
                Chip(R.drawable.ic_print, R.string.onboarding_chip_models)
            ), false
        ),
        Page(
            R.drawable.ic_ob_pdf, R.string.onboarding_3_title, R.string.onboarding_3_desc,
            R.string.onboarding_badge_3, Gravity.TOP or Gravity.END,
            listOf(
                Chip(R.drawable.ic_pdf_file, R.string.onboarding_chip_esign),
                Chip(R.drawable.ic_ai_application, R.string.onboarding_chip_ai_pdf)
            ), false
        )
    )

    private lateinit var binding: ActivityOnboardingBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.pager.adapter = PageAdapter()
        binding.pager.setPageTransformer { page, position ->
            // Gentle fade + slide so the hero feels like it floats between pages.
            page.alpha = 1f - abs(position) * 0.6f
            page.translationX = -position * page.width * 0.1f
        }
        buildDots()
        binding.pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) = render(position)
        })

        binding.btnSkip.setOnClickListener { finishOnboarding() }
        binding.btnNext.setOnClickListener {
            val next = binding.pager.currentItem + 1
            if (next < pages.size) binding.pager.currentItem =
                next else finishOnboarding()
        }
        render(0)

    }

    private fun buildDots() {
        val density = resources.displayMetrics.density
        repeat(pages.size) {
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams((8 * density).toInt(), (8 * density).toInt()).also {
                    it.marginStart = (4 * density).toInt()
                    it.marginEnd = (4 * density).toInt()
                }
            }
            binding.dots.addView(dot)
        }
    }

    private fun render(position: Int) {
        val density = resources.displayMetrics.density
        for (i in 0 until binding.dots.childCount) {
            val dot = binding.dots.getChildAt(i)
            val active = i == position
            dot.setBackgroundResource(if (active) R.drawable.bg_ob_dot_active else R.drawable.bg_ob_dot_inactive)
            dot.layoutParams = (dot.layoutParams as LinearLayout.LayoutParams).also {
                it.width = ((if (active) 24 else 8) * density).toInt()
            }
        }
        binding.tvStep.text = getString(R.string.onboarding_step, position + 1, pages.size)
        binding.dots.contentDescription = getString(R.string.cd_page_indicator, position + 1, pages.size)
        val last = position == pages.size - 1
        binding.btnNext.setText(if (last) R.string.onboarding_get_started else R.string.onboarding_next)
        binding.btnSkip.visibility = if (last) View.INVISIBLE else View.VISIBLE
    }

    private fun finishOnboarding() {
        markDone(this)
        startActivity(Intent(this, MainActivity::class.java))
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    private inner class PageAdapter : RecyclerView.Adapter<PageAdapter.Holder>() {
        inner class Holder(val b: ItemOnboardingPageBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemOnboardingPageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount() = pages.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val page = pages[position]
            holder.b.ivHero.setImageResource(page.icon)
            holder.b.ivHero.imageTintList =
                android.content.res.ColorStateList.valueOf(getColor(R.color.colorPrimary))
            holder.b.tvDesc.setText(page.desc)

            // Last line of the title (after "\n") is highlighted, e.g. "in seconds"
            val title = getString(page.title)
            val split = title.lastIndexOf('\n')
            holder.b.tvTitle.text = if (split > 0) SpannableString(title).apply {
                setSpan(
                    ForegroundColorSpan(getColor(R.color.colorSecondary)), split + 1, title.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            } else title

            holder.b.tvBadge.setText(page.badge)
            (holder.b.tvBadge.layoutParams as FrameLayout.LayoutParams).gravity = page.badgeGravity
            holder.b.tvBadge.setCompoundDrawablesRelativeWithIntrinsicBounds(
                if (position == 0) R.drawable.ob_dot_green else 0, 0, 0, 0
            )

            holder.b.chipsTop.removeAllViews()
            holder.b.chipsBottom.removeAllViews()
            val target = if (page.chipsOnTop) holder.b.chipsTop else holder.b.chipsBottom
            page.chips.forEach { chip ->
                val v = LayoutInflater.from(target.context).inflate(R.layout.item_ob_chip, target, false)
                v.findViewById<ImageView>(R.id.chip_icon).apply {
                    setImageResource(chip.icon)
                    setColorFilter(getColor(R.color.colorPrimary))
                }
                v.findViewById<TextView>(R.id.chip_text).setText(chip.text)
                target.addView(v)
            }
        }
    }

    companion object {
        private const val KEY_DONE = "onboarding_done"

        fun isDone(context: Context): Boolean = App.preferenceSingleton.getOnBoardingsBooleansPrefrences(KEY_DONE)

        fun markDone(context: Context) = App.preferenceSingleton.saveOnBoardingsBooleansPrefrences(KEY_DONE, true)
    }
}
