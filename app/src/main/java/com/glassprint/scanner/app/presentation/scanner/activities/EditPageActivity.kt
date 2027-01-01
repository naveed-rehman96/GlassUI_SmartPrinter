package com.glassprint.scanner.app.presentation.scanner.activities

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityEditPageBinding
import com.glassprint.scanner.app.presentation.scanner.tensor.DocumentDetector
import com.glassprint.scanner.app.presentation.scanner.tensor.DocumentEnhancer
import com.glassprint.scanner.app.presentation.scanner.tensor.PerspectiveTransformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc
import java.io.FileOutputStream

class EditPageActivity : AppCompatActivity() {

    // ── Companion ──────────────────────────────────────────────────────────────

    companion object {
        private const val EXTRA_PATH  = "extra_edit_path"
        private const val EXTRA_INDEX = "extra_edit_index"

        fun createIntent(context: Context, imagePath: String, pageIndex: Int): Intent =
            Intent(context, EditPageActivity::class.java)
                .putExtra(EXTRA_PATH, imagePath)
                .putExtra(EXTRA_INDEX, pageIndex)
    }

    // ── State ──────────────────────────────────────────────────────────────────

    private enum class Mode { CROP, ROTATE, FILTER }
    private enum class FilterType(@StringRes val labelRes: Int) {
        ORIGINAL(R.string.filter_original),
        ENHANCED(R.string.filter_enhanced),
        GRAYSCALE(R.string.filter_grayscale),
        BW(R.string.filter_bw)
    }

    private lateinit var binding: ActivityEditPageBinding
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private lateinit var filePath: String
    private var pageIndex = -1

    /** Always reflects the latest committed state — starts as the file bitmap. */
    private lateinit var workingBitmap: Bitmap

    private var currentMode  = Mode.CROP
    private var selectedFilter = FilterType.ORIGINAL
    private var filterPreviewBitmap: Bitmap? = null

    // ── Lifecycle ──────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditPageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        filePath  = intent.getStringExtra(EXTRA_PATH)  ?: run { finish(); return }
        pageIndex = intent.getIntExtra(EXTRA_INDEX, -1)

        scope.launch {
            val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(filePath) }
            if (bmp == null) { finish(); return@launch }
            workingBitmap = bmp
            setupFilterStrip()
            setupListeners()
            switchMode(Mode.CROP)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    // ── Tab switching ──────────────────────────────────────────────────────────

    private fun switchMode(mode: Mode) {
        currentMode = mode

        // Highlight active tab
        listOf(Mode.CROP to binding.tabCrop, Mode.ROTATE to binding.tabRotate, Mode.FILTER to binding.tabFilter)
            .forEach { (m, tv) ->
                tv.setTextColor(if (m == mode) Color.WHITE else Color.argb(128, 255, 255, 255))
                tv.setTypeface(null, if (m == mode) Typeface.BOLD else Typeface.NORMAL)
            }

        // Show/hide mode-specific views
        binding.cropView.visibility       = if (mode == Mode.CROP)   View.VISIBLE else View.GONE
        binding.ivPreview.visibility       = if (mode != Mode.CROP)   View.VISIBLE else View.GONE
        binding.btnApplyCrop.visibility    = if (mode == Mode.CROP)   View.VISIBLE else View.GONE
        binding.llRotateControls.visibility = if (mode == Mode.ROTATE) View.VISIBLE else View.GONE
        binding.llFilterControls.visibility = if (mode == Mode.FILTER) View.VISIBLE else View.GONE

        when (mode) {
            Mode.CROP -> {
                binding.cropView.setBitmap(workingBitmap, null)
                autoDetectCorners()
            }
            Mode.ROTATE -> binding.ivPreview.setImageBitmap(workingBitmap)
            Mode.FILTER -> {
                selectedFilter = FilterType.ORIGINAL
                filterPreviewBitmap = null
                binding.ivPreview.setImageBitmap(workingBitmap)
                updateFilterChipSelection()
            }
        }
    }

    // ── Auto-detect corners for crop mode ─────────────────────────────────────

    private fun autoDetectCorners() {
        scope.launch {
            val corners = withContext(Dispatchers.Default) {
                DocumentDetector.detect(workingBitmap)?.corners
            }
            // CropAdjustView defaults to full-image corners when null is passed
            binding.cropView.setBitmap(workingBitmap, corners)
        }
    }

    // ── Listeners ─────────────────────────────────────────────────────────────

    private fun setupListeners() {
        binding.btnBack.setOnClickListener { finish() }
        binding.tabCrop.setOnClickListener   { switchMode(Mode.CROP) }
        binding.tabRotate.setOnClickListener { switchMode(Mode.ROTATE) }
        binding.tabFilter.setOnClickListener { switchMode(Mode.FILTER) }

        binding.btnApplyCrop.setOnClickListener { applyCrop() }
        binding.btnRotateCcw.setOnClickListener { rotate(-90f) }
        binding.btnRotateCw.setOnClickListener  { rotate(90f) }
        binding.btnApplyFilter.setOnClickListener { applyFilter() }

        binding.btnDone.setOnClickListener { saveAndFinish() }
    }

    // ── Filter strip ──────────────────────────────────────────────────────────

    private fun setupFilterStrip() {
        val dp = resources.displayMetrics.density
        FilterType.entries.forEach { type ->
            val chip = TextView(this).apply {
                text = getString(type.labelRes)
                textSize = 12f
                setTextColor(Color.WHITE)
                setPadding(
                    (14 * dp).toInt(), (8 * dp).toInt(),
                    (14 * dp).toInt(), (8 * dp).toInt()
                )
                setBackgroundResource(R.drawable.bg_splash_chip)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = (8 * dp).toInt() }
                layoutParams = lp
                setOnClickListener { selectFilter(type) }
            }
            binding.llFilterChips.addView(chip)
        }
    }

    private fun selectFilter(type: FilterType) {
        selectedFilter = type
        updateFilterChipSelection()
        previewFilter(type)
    }

    private fun updateFilterChipSelection() {
        FilterType.entries.forEachIndexed { i, type ->
            val chip = binding.llFilterChips.getChildAt(i) as? TextView ?: return@forEachIndexed
            val isSelected = type == selectedFilter
            chip.setTextColor(if (isSelected) Color.BLACK else Color.WHITE)
            chip.backgroundTintList = ColorStateList.valueOf(
                if (isSelected) Color.WHITE else Color.argb(80, 255, 255, 255)
            )
        }
    }

    private fun previewFilter(type: FilterType) {
        scope.launch {
            val preview =
                withContext(Dispatchers.Default) { applyFilterToBitmap(workingBitmap, type) }
            filterPreviewBitmap = preview
            binding.ivPreview.setImageBitmap(preview)
        }
    }

    // ── Operations ────────────────────────────────────────────────────────────

    private fun applyCrop() {
        setUiBusy(true)
        scope.launch {
            val corners = binding.cropView.getCorners()
            val cropped = withContext(Dispatchers.Default) {
                PerspectiveTransformer.transform(workingBitmap, corners)
            }
            workingBitmap = cropped
            setUiBusy(false)
            UiFeedback.show(this@EditPageActivity, getString(R.string.toast_crop_applied), FeedbackKind.SUCCESS)
            switchMode(Mode.CROP)
        }
    }

    private fun rotate(degrees: Float) {
        scope.launch {
            val rotated = withContext(Dispatchers.Default) {
                val m = Matrix().apply { postRotate(degrees) }
                Bitmap.createBitmap(
                    workingBitmap,
                    0,
                    0,
                    workingBitmap.width,
                    workingBitmap.height,
                    m,
                    true
                )
            }
            workingBitmap = rotated
            binding.ivPreview.setImageBitmap(workingBitmap)
        }
    }

    private fun applyFilter() {
        if (selectedFilter == FilterType.ORIGINAL) {
            UiFeedback.show(this, getString(R.string.toast_no_filter_applied), FeedbackKind.SUCCESS)
            return
        }
        setUiBusy(true)
        scope.launch {
            val filtered = withContext(Dispatchers.Default) {
                applyFilterToBitmap(workingBitmap, selectedFilter)
            }
            workingBitmap = filtered
            filterPreviewBitmap = null
            setUiBusy(false)
            binding.ivPreview.setImageBitmap(workingBitmap)
            UiFeedback.show(this@EditPageActivity, getString(R.string.toast_filter_applied, getString(selectedFilter.labelRes)), FeedbackKind.SUCCESS)
        }
    }

    private fun applyFilterToBitmap(src: Bitmap, type: FilterType): Bitmap = when (type) {
        FilterType.ORIGINAL  -> src
        FilterType.ENHANCED  -> DocumentEnhancer.enhance(src)
        FilterType.GRAYSCALE -> toGrayscale(src)
        FilterType.BW        -> toBW(src)
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    private fun saveAndFinish() {
        setUiBusy(true)
        scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    FileOutputStream(filePath).use { out ->
                        workingBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                }.isSuccess
            }
            setUiBusy(false)
            if (success) {
                setResult(RESULT_OK)
                finish()
            } else {
                UiFeedback.show(this@EditPageActivity, getString(R.string.error_processing), FeedbackKind.ERROR)
            }
        }
    }

    // ── Image filters (OpenCV) ─────────────────────────────────────────────────

    private fun toGrayscale(bitmap: Bitmap): Bitmap {
        val src = Mat(); Utils.bitmapToMat(bitmap, src)
        val gray = Mat(); Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
        val rgba = Mat(); Imgproc.cvtColor(gray, rgba, Imgproc.COLOR_GRAY2RGBA)
        src.release(); gray.release()
        val out = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(rgba, out); rgba.release()
        return out
    }

    private fun toBW(bitmap: Bitmap): Bitmap {
        val src = Mat(); Utils.bitmapToMat(bitmap, src)
        val gray = Mat(); Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGBA2GRAY)
        val bw = Mat()
        Imgproc.adaptiveThreshold(gray, bw, 255.0,
            Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, 21, 10.0)
        val rgba = Mat(); Imgproc.cvtColor(bw, rgba, Imgproc.COLOR_GRAY2RGBA)
        src.release(); gray.release(); bw.release()
        val out = Bitmap.createBitmap(rgba.cols(), rgba.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(rgba, out); rgba.release()
        return out
    }

    // ── UI helpers ─────────────────────────────────────────────────────────────

    private fun setUiBusy(busy: Boolean) {
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        binding.btnDone.isEnabled       = !busy
        binding.btnApplyCrop.isEnabled  = !busy
        binding.btnApplyFilter.isEnabled = !busy
        binding.btnRotateCw.isEnabled   = !busy
        binding.btnRotateCcw.isEnabled  = !busy
    }
}