package com.glassprint.scanner.app.presentation.scanner.activities

import com.glassprint.scanner.app.util.ui.CoachMark
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityScanCropBinding
import com.glassprint.scanner.app.util.showSavePdfDialog
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

class ScanCropActivity : AppCompatActivity() {

    companion object {
        private const val EXTRA_PATH = "extra_scan_path"
        fun createIntent(context: Context, imagePath: String): Intent =
            Intent(context, ScanCropActivity::class.java).putExtra(EXTRA_PATH, imagePath)
    }

    private lateinit var binding: ActivityScanCropBinding
    private lateinit var bitmap: Bitmap
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScanCropBinding.inflate(layoutInflater)
        setContentView(binding.root)
        CoachMark.showOnce(this, "scan_crop", com.glassprint.scanner.app.R.string.coach_crop_edges)

        val path = intent.getStringExtra(EXTRA_PATH) ?: run { finish(); return }
        bitmap = BitmapFactory.decodeFile(path)

        binding.ivScannedDoc.setImageBitmap(bitmap)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnRetake.setOnClickListener { finish() }
        binding.btnSaveImage.setOnClickListener { saveImage() }
        binding.btnConvertPdf.setOnClickListener { convertToPdf() }
    }

    private fun saveImage() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                        ?: cacheDir
                    val file = File(dir, "ScannedDoc_${System.currentTimeMillis()}.jpg")
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    file.name
                }.getOrNull()
            }
            if (saved != null)
                UiFeedback.show(this@ScanCropActivity, getString(R.string.toast_saved_file, saved), FeedbackKind.SUCCESS)
            else
                UiFeedback.show(this@ScanCropActivity, R.string.toast_save_failed, FeedbackKind.ERROR)
        }
    }

    private fun convertToPdf() {
        binding.btnConvertPdf.isEnabled = false
        binding.btnConvertPdf.text = getString(R.string.converting)

        scope.launch {
            val pdfFile = withContext(Dispatchers.IO) { buildPdf(bitmap) }
            binding.btnConvertPdf.isEnabled = true
            binding.btnConvertPdf.text = getString(R.string.scanner_convert_pdf)

            if (pdfFile != null) {
                showSavePdfDialog(pdfFile, "Scanned")
            } else {
                UiFeedback.show(this@ScanCropActivity, getString(R.string.scanner_pdf_failed), FeedbackKind.ERROR)
            }
        }
    }

    private fun buildPdf(bmp: Bitmap): File? = runCatching {
        PDFBoxResourceLoader.init(applicationContext)

        val document = PDDocument()
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val page = PDPage(PDRectangle(w, h))
        document.addPage(page)

        // JPEG-compress the bitmap to keep PDF size small
        val jpeg = ByteArrayOutputStream().also {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
        }.toByteArray()

        val pdImage = JPEGFactory.createFromByteArray(document, jpeg)

        PDPageContentStream(document, page).use { cs ->
            cs.drawImage(pdImage, 0f, 0f, w, h)
        }

        val out = File(cacheDir, "scan_${System.currentTimeMillis()}.pdf")
        document.save(out)
        document.close()
        out
    }.getOrNull()

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }
}
