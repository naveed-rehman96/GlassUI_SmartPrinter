package com.glassprint.scanner.app.presentation.print

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPrintBinding
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Pick a photo, then print it through the same print sheet as every other document. */
class PrintActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPrintBinding
    private var bitmap: Bitmap? = null

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) loadImage(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPrintBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }
        binding.ivDocumentPreview.setOnClickListener { launchPicker() }
        binding.btnPrintImage.setOnClickListener { onPrintClicked() }

        if (savedInstanceState == null) launchPicker()
    }

    private fun launchPicker() =
        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    private fun loadImage(uri: Uri) {
        lifecycleScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching { contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
            }
            if (decoded == null) {
                UiFeedback.show(this@PrintActivity, R.string.msg_image_load_failed, FeedbackKind.ERROR)
                return@launch
            }
            bitmap = decoded
            binding.ivDocumentPreview.setImageBitmap(decoded)
            binding.layoutSelectHint.visibility = View.GONE
        }
    }

    private fun onPrintClicked() {
        val source = bitmap
        if (source == null) {
            launchPicker()
            return
        }
        binding.progressPrint.visibility = View.VISIBLE
        binding.btnPrintImage.isEnabled = false
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { writeA4Pdf(source) } }
            binding.progressPrint.visibility = View.GONE
            binding.btnPrintImage.isEnabled = true
            result
                .onSuccess { PrintCoordinator.print(this@PrintActivity, it, getString(R.string.print_image)) }
                .onFailure { UiFeedback.show(this@PrintActivity, it.toUserMessage(this@PrintActivity), FeedbackKind.ERROR) }
        }
    }

    private fun writeA4Pdf(source: Bitmap): File {
        val pageW = 595
        val pageH = 842
        val scale = minOf(pageW.toFloat() / source.width, pageH.toFloat() / source.height)
        val w = source.width * scale
        val h = source.height * scale
        val left = (pageW - w) / 2f
        val top = (pageH - h) / 2f
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            page.canvas.drawBitmap(source, null, RectF(left, top, left + w, top + h), null)
            doc.finishPage(page)
            val dir = File(cacheDir, "image_print").also { it.mkdirs() }
            val out = File(dir, "print_${System.currentTimeMillis()}.pdf")
            FileOutputStream(out).use { doc.writeTo(it) }
            return out
        } finally {
            doc.close()
        }
    }
}
