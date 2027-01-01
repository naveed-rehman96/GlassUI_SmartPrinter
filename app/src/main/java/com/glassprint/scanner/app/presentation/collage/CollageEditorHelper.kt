package com.glassprint.scanner.app.presentation.collage

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.DialogCollageOptionsBinding
import java.io.File
import java.io.FileOutputStream

data class CollageConfig(
    var ratioIndex: Int = 0,
    var spacingDp: Int = 10,
    var radiusDp: Int = 0,
    var borderOn: Boolean = false,
    var selectedBgColor: Int = Color.WHITE,
    var selectedFilter: Int = 0,
    var caption: String = ""
) {
    fun putInto(intent: Intent) {
        intent.putExtra(EXTRA_RATIO_INDEX, ratioIndex)
        intent.putExtra(EXTRA_SPACING_DP, spacingDp)
        intent.putExtra(EXTRA_RADIUS_DP, radiusDp)
        intent.putExtra(EXTRA_BORDER_ON, borderOn)
        intent.putExtra(EXTRA_BG_COLOR, selectedBgColor)
        intent.putExtra(EXTRA_FILTER_INDEX, selectedFilter)
        intent.putExtra(EXTRA_CAPTION, caption)
    }

    companion object {
        private const val EXTRA_RATIO_INDEX = "extra_collage_ratio_index"
        private const val EXTRA_SPACING_DP = "extra_collage_spacing_dp"
        private const val EXTRA_RADIUS_DP = "extra_collage_radius_dp"
        private const val EXTRA_BORDER_ON = "extra_collage_border_on"
        private const val EXTRA_BG_COLOR = "extra_collage_bg_color"
        private const val EXTRA_FILTER_INDEX = "extra_collage_filter_index"
        private const val EXTRA_CAPTION = "extra_collage_caption"

        fun fromIntent(intent: Intent): CollageConfig = CollageConfig(
            ratioIndex = intent.getIntExtra(EXTRA_RATIO_INDEX, 0),
            spacingDp = intent.getIntExtra(EXTRA_SPACING_DP, 10),
            radiusDp = intent.getIntExtra(EXTRA_RADIUS_DP, 0),
            borderOn = intent.getBooleanExtra(EXTRA_BORDER_ON, false),
            selectedBgColor = intent.getIntExtra(EXTRA_BG_COLOR, Color.WHITE),
            selectedFilter = intent.getIntExtra(EXTRA_FILTER_INDEX, 0),
            caption = intent.getStringExtra(EXTRA_CAPTION) ?: ""
        )
    }
}

object CollageEditorHelper {

    data class RatioOption(val labelRes: Int, val ratio: Float)

    val canvasRatios = listOf(
        RatioOption(R.string.ratio_1_1, 1f),
        RatioOption(R.string.ratio_4_3, 4f / 3f),
        RatioOption(R.string.ratio_16_9, 16f / 9f),
        RatioOption(R.string.page_size_a4, 595f / 842f)
    )

    val bgColors = listOf(
        Color.WHITE,
        Color.BLACK,
        Color.parseColor("#E0E0E0"),
        Color.parseColor("#90CAF9"),
        Color.parseColor("#FFF59D")
    )

    val filterLabels = listOf("Normal", "Grayscale", "Sepia", "Warm")

    fun showEditDialog(
        activity: AppCompatActivity,
        config: CollageConfig,
        showManagePhotos: Boolean = false,
        onManagePhotos: (() -> Unit)? = null,
        onApplied: (CollageConfig) -> Unit
    ) {
        val dialogBinding = DialogCollageOptionsBinding.inflate(LayoutInflater.from(activity))
        val density = activity.resources.displayMetrics.density

        var tempRatioIndex = config.ratioIndex.coerceIn(0, canvasRatios.lastIndex)
        var tempBgColor = config.selectedBgColor
        var tempFilter = config.selectedFilter

        dialogBinding.seekSpacing.progress = config.spacingDp
        dialogBinding.seekRadius.progress = config.radiusDp
        dialogBinding.switchBorder.isChecked = config.borderOn
        dialogBinding.etCaption.setText(config.caption)

        // Ratio chips
        val ratioChips = mutableListOf<TextView>()
        canvasRatios.forEachIndexed { index, option ->
            val chip = TextView(activity).apply {
                text = activity.getString(option.labelRes)
                textSize = 12f
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setBackgroundResource(if (index == tempRatioIndex) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
                setTextColor(ContextCompat.getColor(activity, if (index == tempRatioIndex) R.color.white else R.color.colorTextPrimary))
                setOnClickListener {
                    tempRatioIndex = index
                    ratioChips.forEachIndexed { i, v ->
                        v.setBackgroundResource(if (i == index) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
                        v.setTextColor(ContextCompat.getColor(activity, if (i == index) R.color.white else R.color.colorTextPrimary))
                    }
                }
            }
            ratioChips.add(chip)
            dialogBinding.llRatioChips.addView(chip)
        }

        // Background color swatches
        val swatchViews = mutableListOf<Pair<View, Int>>()
        fun updateSwatches() {
            swatchViews.forEach { (view, c) ->
                val isSelected = c == tempBgColor
                view.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    setStroke(
                        ((if (isSelected) 3f else 1f) * density).toInt(),
                        ContextCompat.getColor(activity, if (isSelected) R.color.colorPrimary else R.color.colorBorder)
                    )
                }
                view.scaleX = if (isSelected) 1.12f else 1f
                view.scaleY = if (isSelected) 1.12f else 1f
            }
        }
        bgColors.forEach { color ->
            val swatch = View(activity).apply {
                val size = (32 * density).toInt()
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    marginEnd = (12 * density).toInt()
                    topMargin = (2 * density).toInt()
                    bottomMargin = (2 * density).toInt()
                }
                setOnClickListener {
                    tempBgColor = color
                    updateSwatches()
                }
            }
            swatchViews.add(swatch to color)
            dialogBinding.llBackgroundSwatches.addView(swatch)
        }
        updateSwatches()

        // Filter chips
        val filterChips = mutableListOf<TextView>()
        filterLabels.forEachIndexed { index, label ->
            val chip = TextView(activity).apply {
                text = label
                textSize = 12f
                setPadding((14 * density).toInt(), (8 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * density).toInt() }
                setBackgroundResource(if (index == tempFilter) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
                setTextColor(ContextCompat.getColor(activity, if (index == tempFilter) R.color.white else R.color.colorTextPrimary))
                setOnClickListener {
                    tempFilter = index
                    filterChips.forEachIndexed { i, v ->
                        v.setBackgroundResource(if (i == index) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
                        v.setTextColor(ContextCompat.getColor(activity, if (i == index) R.color.white else R.color.colorTextPrimary))
                    }
                }
            }
            filterChips.add(chip)
            dialogBinding.llFilterChips.addView(chip)
        }

        val dialog = AlertDialog.Builder(activity).setView(dialogBinding.root).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        if (showManagePhotos && onManagePhotos != null) {
            dialogBinding.btnManagePhotos.visibility = View.VISIBLE
            dialogBinding.btnManagePhotos.setOnClickListener {
                config.ratioIndex = tempRatioIndex
                config.spacingDp = dialogBinding.seekSpacing.progress
                config.radiusDp = dialogBinding.seekRadius.progress
                config.borderOn = dialogBinding.switchBorder.isChecked
                config.selectedBgColor = tempBgColor
                config.selectedFilter = tempFilter
                config.caption = dialogBinding.etCaption.text.toString().trim()
                dialog.dismiss()
                onManagePhotos()
            }
        } else {
            dialogBinding.btnManagePhotos.visibility = View.GONE
        }

        dialogBinding.btnApplyOptions.setOnClickListener {
            config.ratioIndex = tempRatioIndex
            config.spacingDp = dialogBinding.seekSpacing.progress
            config.radiusDp = dialogBinding.seekRadius.progress
            config.borderOn = dialogBinding.switchBorder.isChecked
            config.selectedBgColor = tempBgColor
            config.selectedFilter = tempFilter
            config.caption = dialogBinding.etCaption.text.toString().trim()
            dialog.dismiss()
            onApplied(config)
        }
        dialog.show()
    }

    fun buildCollageImage(context: Context, uris: List<Uri>, config: CollageConfig): File {
        val ratio = canvasRatios.getOrElse(config.ratioIndex) { canvasRatios[0] }.ratio
        val canvasW = 1200
        val canvasH = (canvasW / ratio).toInt()
        val density = context.resources.displayMetrics.density
        val margin = 20
        val gap = (config.spacingDp * density).toInt()
        val radius = (config.radiusDp * density)
        val captionSpace = if (config.caption.isNotBlank()) (48 * density).toInt() else 0

        val cols = if (uris.size <= 4) 2 else 3
        val rows = (uris.size + cols - 1) / cols
        val gridW = canvasW - margin * 2
        val gridH = canvasH - margin * 2 - captionSpace
        val cellW = (gridW - gap * (cols - 1)) / cols
        val cellH = (gridH - gap * (rows - 1)) / rows

        var bitmap = Bitmap.createBitmap(canvasW, canvasH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(config.selectedBgColor)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
            color = if (config.selectedBgColor == Color.BLACK) Color.WHITE else Color.BLACK
        }

        uris.forEachIndexed { i, uri ->
            val col = i % cols
            val row = i / cols
            val left = (margin + col * (cellW + gap)).toFloat()
            val top = (margin + row * (cellH + gap)).toFloat()
            val dest = RectF(left, top, left + cellW, top + cellH)

            val photo = loadSampledBitmap(context, uri) ?: return@forEachIndexed
            val src = centerCropSrc(photo.width, photo.height, dest)

            canvas.save()
            val clipPath = Path().apply { addRoundRect(dest, radius, radius, Path.Direction.CW) }
            canvas.clipPath(clipPath)
            canvas.drawBitmap(photo, src, dest, null)
            canvas.restore()
            if (config.borderOn) canvas.drawRoundRect(dest, radius, radius, borderPaint)
            photo.recycle()
        }

        if (config.caption.isNotBlank()) {
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (config.selectedBgColor == Color.BLACK) Color.WHITE else Color.BLACK
                textSize = 26f * density
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            canvas.drawText(config.caption, canvasW / 2f, (canvasH - captionSpace / 2f) + 8f * density, textPaint)
        }

        bitmap = applyFilter(bitmap, config.selectedFilter)

        val dir = File(context.cacheDir, "collage").also { it.mkdirs() }
        val outFile = File(dir, "collage_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return outFile
    }

    private fun applyFilter(src: Bitmap, filterIndex: Int): Bitmap {
        if (filterIndex == 0) return src
        val matrix = when (filterIndex) {
            1 -> ColorMatrix().apply { setSaturation(0f) } // Grayscale
            2 -> ColorMatrix(
                floatArrayOf(
                    0.393f, 0.769f, 0.189f, 0f, 0f,
                    0.349f, 0.686f, 0.168f, 0f, 0f,
                    0.272f, 0.534f, 0.131f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            ) // Sepia
            else -> ColorMatrix(
                floatArrayOf(
                    1.1f, 0f, 0f, 0f, 12f,
                    0f, 1.02f, 0f, 0f, 6f,
                    0f, 0f, 0.92f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            ) // Warm
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(matrix) }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun centerCropSrc(bw: Int, bh: Int, dest: RectF): Rect {
        val dw = dest.width()
        val dh = dest.height()
        val scale = maxOf(dw / bw, dh / bh)
        val scaledW = bw * scale
        val scaledH = bh * scale
        val srcLeft = ((scaledW - dw) / 2f / scale).toInt().coerceAtLeast(0)
        val srcTop = ((scaledH - dh) / 2f / scale).toInt().coerceAtLeast(0)
        val srcRight = (srcLeft + dw / scale).toInt().coerceAtMost(bw)
        val srcBottom = (srcTop + dh / scale).toInt().coerceAtMost(bh)
        return Rect(srcLeft, srcTop, srcRight, srcBottom)
    }

    private fun loadSampledBitmap(context: Context, uri: Uri): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > 1000 || opts.outHeight / sample > 1000) sample *= 2
            opts.inSampleSize = sample
            opts.inJustDecodeBounds = false
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }
}
