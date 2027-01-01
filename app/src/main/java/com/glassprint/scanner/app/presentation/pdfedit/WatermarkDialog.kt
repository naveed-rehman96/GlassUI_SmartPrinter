package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogWatermarkBinding
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.appButton
import com.glassprint.scanner.app.util.ui.findActivityOrNull

/** Collects watermark settings; the result is applied to every page by [PdfEditOps.addWatermark]. */
object WatermarkDialog {

    private val colors = listOf(
        Color.BLACK to R.string.pe_color_black,
        Color.parseColor("#E53935") to R.string.pe_color_red,
        Color.parseColor("#1E88E5") to R.string.pe_color_blue,
        Color.parseColor("#43A047") to R.string.pe_color_green,
        Color.parseColor("#FB8C00") to R.string.pe_color_orange
    )

    fun show(context: Context, onResult: (PdfEditOps.WatermarkSpec) -> Unit) {
        val activity = context.findActivityOrNull() ?: return
        if (activity.isFinishing || activity.isDestroyed) return

        val themed = ContextThemeWrapper(context, R.style.ThemeOverlay_App_Dialog)
        val binding = DialogWatermarkBinding.inflate(LayoutInflater.from(themed))
        val dialog = androidx.appcompat.app.AlertDialog.Builder(context).setView(binding.root).create()
        val density = context.resources.displayMetrics.density

        var family = 0
        var style = 0
        var color = colors[0].first
        var position = 4

        binding.etWmText.setText(context.getString(R.string.confidential_default).uppercase())
        binding.seekWmSize.progress = 6      // 6% .. 20% of the page width
        binding.seekWmOpacity.progress = 30  // 10% .. 100%
        binding.seekWmRotation.progress = 135 // -90 .. 90 degrees, 45 = diagonal

        chips(binding.rowWmFont, listOf(R.string.font_helvetica, R.string.font_times, R.string.font_courier), family) { family = it }
        chips(binding.rowWmStyle, listOf(R.string.style_regular, R.string.style_bold, R.string.style_italic), style) { style = it }

        fun buildColors() {
            binding.rowWmColors.removeAllViews()
            colors.forEach { (value, name) ->
                val selected = value == color
                binding.rowWmColors.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(value)
                        setStroke(((if (selected) 3 else 1) * density).toInt(), ContextCompat.getColor(context, if (selected) R.color.colorPrimary else R.color.colorBorder))
                    }
                    contentDescription = context.getString(R.string.pe_color, context.getString(name))
                    layoutParams = LinearLayout.LayoutParams((30 * density).toInt(), (30 * density).toInt()).also { it.marginEnd = (10 * density).toInt() }
                    setOnClickListener { color = value; buildColors() }
                })
            }
        }
        buildColors()

        val positionNames = listOf(
            R.string.pos_top_left, R.string.pos_top_center, R.string.pos_top_right,
            R.string.pos_middle_left, R.string.align_middle_center, R.string.pos_middle_right,
            R.string.pos_bottom_left, R.string.pos_bottom_center, R.string.pos_bottom_right
        )
        fun buildGrid() {
            binding.gridWmPosition.removeAllViews()
            positionNames.forEachIndexed { i, name ->
                val selected = i == position
                binding.gridWmPosition.addView(View(context).apply {
                    background = GradientDrawable().apply {
                        cornerRadius = 8 * density
                        setColor(if (selected) ContextCompat.getColor(context, R.color.colorPrimary) else ContextCompat.getColor(context, R.color.colorPrimaryContainer))
                    }
                    contentDescription = context.getString(name)
                    layoutParams = GridLayout.LayoutParams().also {
                        it.width = (52 * density).toInt(); it.height = (36 * density).toInt()
                        it.setMargins((3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt(), (3 * density).toInt())
                    }
                    setOnClickListener { position = i; buildGrid() }
                })
            }
        }
        buildGrid()

        val gap = (8 * density).toInt()
        binding.llButtons.addView(appButton(context, R.style.AppButton, context.getString(R.string.pe_wm_apply)) {
            val text = binding.etWmText.text.toString().trim()
            when {
                text.isEmpty() -> UiFeedback.show(context, R.string.pe_text_empty, FeedbackKind.WARNING)
                !PdfEditOps.isSupportedText(text) -> UiFeedback.show(context, R.string.pe_wm_text_invalid, FeedbackKind.WARNING)
                else -> {
                    dialog.dismiss()
                    onResult(
                        PdfEditOps.WatermarkSpec(
                            text = text, family = family, style = style,
                            sizeNorm = (6 + binding.seekWmSize.progress) / 100f,
                            opacity = (10 + binding.seekWmOpacity.progress) / 100f,
                            rotationDeg = (binding.seekWmRotation.progress - 90).toFloat(),
                            color = color, position = position
                        )
                    )
                }
            }
        })
        binding.llButtons.addView(appButton(context, R.style.AppButton_Text, context.getString(R.string.btn_cancel), gap) { dialog.dismiss() })

        dialog.window?.setBackgroundDrawable(InsetDrawable(ColorDrawable(Color.TRANSPARENT), (20 * density).toInt()))
        dialog.show()
    }

    /** A single-choice row of text chips. */
    private fun chips(row: LinearLayout, labels: List<Int>, initial: Int, onSelect: (Int) -> Unit) {
        val density = row.resources.displayMetrics.density
        val ink = ContextCompat.getColor(row.context, R.color.colorPrimary)
        val muted = ContextCompat.getColor(row.context, R.color.colorTextSecondary)
        fun render(selected: Int) {
            for (i in 0 until row.childCount) {
                val chip = row.getChildAt(i) as TextView
                chip.setBackgroundResource(if (i == selected) R.drawable.glass_icon_tile else 0)
                chip.setTextColor(if (i == selected) ink else muted)
            }
        }
        labels.forEachIndexed { i, label ->
            row.addView(TextView(row.context).apply {
                setText(label)
                textSize = 14f
                gravity = Gravity.CENTER
                minHeight = (40 * density).toInt()
                setPadding((14 * density).toInt(), 0, (14 * density).toInt(), 0)
                setOnClickListener { onSelect(i); render(i) }
            })
        }
        render(initial)
    }
}
