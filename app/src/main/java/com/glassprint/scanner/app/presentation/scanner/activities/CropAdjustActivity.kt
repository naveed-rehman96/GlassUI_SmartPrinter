package com.glassprint.scanner.app.presentation.scanner.activities

import com.glassprint.scanner.app.util.ui.CoachMark
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityCropAdjustBinding
import com.glassprint.scanner.app.presentation.scanner.tensor.DocumentEnhancer
import com.glassprint.scanner.app.presentation.scanner.tensor.PerspectiveTransformer
import com.glassprint.scanner.app.presentation.scanner.tensor.ScanSessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.Point
import java.io.File
import java.io.FileOutputStream

/**
 * Lets the user fine-tune the document boundary detected by [com.glassprint.scanner.app.presentation.scanner.tensor.DocumentDetector].
 *
 * Receives:
 *   • [EXTRA_IMAGE_PATH] — absolute path of the full-resolution captured JPEG.
 *   • [EXTRA_CORNERS]    — FloatArray(8) encoding the 4 corners as [TL,TR,BR,BL]
 *                          pairs of (x,y) in bitmap pixels. May be absent when
 *                          no document was detected during live scanning.
 *
 * Actions available to the user:
 *   • Drag any corner handle to adjust the crop quad.
 *   • "Crop & Enhance" — applies perspective warp + CLAHE + unsharp mask.
 *   • "Skip"           — adds the raw image to [ScanSessionManager] and returns to the scanner.
 *   • Back / "Retake"  — finishes the activity and returns to the camera.
 */
class CropAdjustActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_IMAGE_PATH = "extra_crop_image_path"
        private const val EXTRA_CORNERS    = "extra_crop_corners"

        fun createIntent(
            context: Context,
            imagePath: String,
            corners: Array<Point>?
        ): Intent = Intent(context, CropAdjustActivity::class.java).apply {
            putExtra(EXTRA_IMAGE_PATH, imagePath)
            if (corners != null && corners.size == 4) {
                putExtra(EXTRA_CORNERS, floatArrayOf(
                    corners[0].x.toFloat(), corners[0].y.toFloat(),
                    corners[1].x.toFloat(), corners[1].y.toFloat(),
                    corners[2].x.toFloat(), corners[2].y.toFloat(),
                    corners[3].x.toFloat(), corners[3].y.toFloat()
                ))
            }
        }
    }

    private lateinit var binding: ActivityCropAdjustBinding
    private lateinit var imagePath: String
    private var bitmap: Bitmap? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    // ── lifecycle ──────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityCropAdjustBinding.inflate(layoutInflater)
        setContentView(binding.root)
        CoachMark.showOnce(this, "scan_crop", com.glassprint.scanner.app.R.string.coach_crop_edges)

        // OpenCV must be ready before any Mat/Utils call
        if (!OpenCVLoader.initLocal()) {
            UiFeedback.show(this, getString(R.string.scanner_opencv_error), FeedbackKind.ERROR, long = true)
            finish(); return
        }

        imagePath = intent.getStringExtra(EXTRA_IMAGE_PATH) ?: run { finish(); return }
        bitmap = BitmapFactory.decodeFile(imagePath) ?: run { finish(); return }

        val initialCorners = intent.getFloatArrayExtra(EXTRA_CORNERS)?.let { f ->
            if (f.size == 8) arrayOf(
                Point(f[0].toDouble(), f[1].toDouble()),
                Point(f[2].toDouble(), f[3].toDouble()),
                Point(f[4].toDouble(), f[5].toDouble()),
                Point(f[6].toDouble(), f[7].toDouble())
            ) else null
        }

        binding.cropView.setBitmap(bitmap!!, initialCorners)
        setupButtons()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        bitmap?.recycle()
        bitmap = null
    }

    // ── buttons ────────────────────────────────────────────────────────────────

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRetake.setOnClickListener { finish() }

        binding.btnSkip.setOnClickListener {
            ScanSessionManager.addPage(imagePath)
            finish()
        }

        binding.btnCrop.setOnClickListener {
            val corners = binding.cropView.getCorners()
            val bmp = bitmap ?: return@setOnClickListener
            startCrop(bmp, corners)
        }
    }

    // ── crop pipeline (off the main thread) ───────────────────────────────────

    private fun startCrop(bmp: Bitmap, corners: Array<Point>) {
        binding.btnCrop.isEnabled  = false
        binding.btnSkip.isEnabled  = false
        binding.progressBar.visibility = View.VISIBLE

        scope.launch {
            val outPath = withContext(Dispatchers.Default) { applyCrop(bmp, corners) }

            binding.progressBar.visibility = View.GONE
            binding.btnCrop.isEnabled  = true
            binding.btnSkip.isEnabled  = true

            if (outPath != null) {
                ScanSessionManager.addPage(outPath)
                finish()
            } else {
                UiFeedback.show(this@CropAdjustActivity, getString(R.string.scanner_capture_failed), FeedbackKind.ERROR)
            }
        }
    }

    /**
     * Runs entirely off the main thread.
     * Warp → CLAHE+unsharp → JPEG → returns the output file path.
     */
    private fun applyCrop(bmp: Bitmap, corners: Array<Point>): String? = runCatching {
        val src = Mat()
        Utils.bitmapToMat(bmp, src)

        val warped   = PerspectiveTransformer.warpMat(src, corners)
        src.release()

        val enhanced = DocumentEnhancer.enhanceMat(warped)
        warped.release()

        val out = Bitmap.createBitmap(enhanced.cols(), enhanced.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(enhanced, out)
        enhanced.release()

        val file = File(cacheDir, "crop_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        out.recycle()

        file.absolutePath
    }.getOrNull()
}
