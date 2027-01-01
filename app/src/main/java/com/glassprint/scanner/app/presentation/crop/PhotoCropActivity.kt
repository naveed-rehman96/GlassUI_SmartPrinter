package com.glassprint.scanner.app.presentation.crop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPhotoCropBinding
import com.glassprint.scanner.app.presentation.imagepreview.ImagePreviewActivity
import com.glassprint.scanner.app.util.ui.CoachMark
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Standalone crop & edit for a single photo: free crop or a fixed ratio, pan/pinch-zoom,
 * rotate, flip and straighten, then routes the cropped JPEG to [ImagePreviewActivity]
 * (save/share/print), same as every other image-producing feature.
 */
class PhotoCropActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPhotoCropBinding
    private var pickedUri: Uri? = null
    private var pendingBitmap: Bitmap? = null
    private var currentRatio: Float? = null // null = Free
    private var lastStraightenDeg = 0f

    private data class RatioOption(val labelRes: Int, val ratio: Float?)

    private val ratioOptions = listOf(
        RatioOption(R.string.crop_ratio_free, null),
        RatioOption(R.string.ratio_1_1, 1f),
        RatioOption(R.string.ratio_4_3, 4f / 3f),
        RatioOption(R.string.ratio_16_9, 16f / 9f),
        RatioOption(R.string.ratio_3_2, 3f / 2f),
        RatioOption(R.string.page_size_a4, 595f / 842f),
        RatioOption(R.string.page_size_letter, 612f / 792f)
    )
    private val ratioChips = mutableListOf<TextView>()

    private val pickImage = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            loadImage(uri)
        } else if (pickedUri == null) {
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPhotoCropBinding.inflate(layoutInflater)
        setContentView(binding.root)
        CoachMark.showOnce(this, "photo_crop", com.glassprint.scanner.app.R.string.coach_crop_photo)

        setupRatioChips()

        binding.btnBack.setOnClickListener { finish() }
        binding.btnReset.setOnClickListener {
            binding.cropImageView.reset()
            binding.seekStraighten.progress = 45
            lastStraightenDeg = 0f
            selectRatioChip(0)
        }
        binding.btnRotate.setOnClickListener { binding.cropImageView.rotate90() }
        binding.btnFlipH.setOnClickListener { binding.cropImageView.flipHorizontal() }
        binding.btnFlipV.setOnClickListener { binding.cropImageView.flipVertical() }
        binding.btnCropDone.setOnClickListener {
            cropAndContinue()
        }

        binding.seekStraighten.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val target = (progress - 45).toFloat() // -45°..+45°
                binding.cropImageView.rotateBy(target - lastStraightenDeg)
                lastStraightenDeg = target
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        binding.root.post { setupFrame() }

        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    }

    private fun setupRatioChips() {
        ratioOptions.forEachIndexed { index, option ->
            val chip = TextView(this).apply {
                text = getString(option.labelRes)
                textSize = 13f
                setTextColor(ContextCompat.getColor(this@PhotoCropActivity, R.color.colorTextPrimary))
                setPadding(28, 14, 28, 14)
                background = ContextCompat.getDrawable(this@PhotoCropActivity, R.drawable.glass_chip_unselected)
                val lp = android.widget.LinearLayout.LayoutParams(
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.marginEnd = 10
                layoutParams = lp
                setOnClickListener {
                    currentRatio = option.ratio
                    selectRatioChip(index)
                    applyFrameForCurrentRatio()
                }
            }
            ratioChips.add(chip)
            binding.llRatioChips.addView(chip)
        }
        selectRatioChip(0)
    }

    private fun selectRatioChip(index: Int) {
        ratioChips.forEachIndexed { i, chip ->
            chip.setBackgroundResource(if (i == index) R.drawable.glass_chip_selected else R.drawable.glass_chip_unselected)
            chip.setTextColor(ContextCompat.getColor(this, if (i == index) R.color.white else R.color.colorTextPrimary))
        }
        currentRatio = ratioOptions[index].ratio
    }

    private fun setupFrame() {
        val stage = binding.cropImageView
        stage.post { applyFrameForCurrentRatio() }
    }

    private fun applyFrameForCurrentRatio() {
        val stage = binding.cropImageView
        val w = stage.width.toFloat()
        val h = stage.height.toFloat()
        if (w <= 0f || h <= 0f) return
        val maxW = w * 0.9f
        val maxH = h * 0.8f
        val ratio = currentRatio
        val frameW: Float
        val frameH: Float
        if (ratio == null) {
            frameW = maxW; frameH = h * 0.7f
        } else if (maxW / ratio <= maxH) {
            frameW = maxW; frameH = maxW / ratio
        } else {
            frameH = maxH; frameW = maxH * ratio
        }
        val left = (w - frameW) / 2f
        val top = (h - frameH) / 2f
        val frame = RectF(left, top, left + frameW, top + frameH)
        binding.cropOverlayView.frameRect = frame
        lastStraightenDeg = 0f
        binding.seekStraighten.progress = 45
        val bmp = pendingBitmap
        if (bmp != null) stage.setBitmap(bmp, frame) else stage.setFrame(frame)
    }

    private fun loadImage(uri: Uri) {
        binding.progressLoading.visibility = View.VISIBLE
        CoroutineScope(Dispatchers.IO).launch {
            val bitmap = runCatching { loadSampledBitmap(uri) }.getOrNull()
            withContext(Dispatchers.Main) {
                binding.progressLoading.visibility = View.GONE
                if (bitmap == null) {
                    UiFeedback.show(this@PhotoCropActivity, R.string.toast_select_photo_first, FeedbackKind.WARNING)
                    finish()
                    return@withContext
                }
                pendingBitmap = bitmap
                val frame = binding.cropOverlayView.frameRect
                if (frame.width() > 0f) binding.cropImageView.setBitmap(bitmap, frame)
            }
        }
    }

    private fun loadSampledBitmap(uri: Uri): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (opts.outWidth / sample > 2000 || opts.outHeight / sample > 2000) sample *= 2
        opts.inSampleSize = sample
        opts.inJustDecodeBounds = false
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }

    private fun cropAndContinue() {
        val cropped = binding.cropImageView.getCroppedBitmap()
        if (cropped == null) {
            UiFeedback.show(this, R.string.toast_select_photo_first, FeedbackKind.WARNING)
            return
        }
        binding.progressLoading.visibility = View.VISIBLE
        binding.btnCropDone.isEnabled = false
        CoroutineScope(Dispatchers.IO).launch {
            val file = runCatching { saveJpeg(cropped) }.getOrNull()
            withContext(Dispatchers.Main) {
                binding.progressLoading.visibility = View.GONE
                binding.btnCropDone.isEnabled = true
                if (file != null) {
                    startActivity(ImagePreviewActivity.createIntent(this@PhotoCropActivity, file, getString(R.string.photo_crop_title)))
                    finish()
                } else {
                    UiFeedback.show(this@PhotoCropActivity, R.string.toast_image_save_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun saveJpeg(bitmap: Bitmap): File {
        val dir = File(cacheDir, "crop").also { it.mkdirs() }
        val out = File(dir, "crop_${System.currentTimeMillis()}.jpg")
        FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
        return out
    }
}
