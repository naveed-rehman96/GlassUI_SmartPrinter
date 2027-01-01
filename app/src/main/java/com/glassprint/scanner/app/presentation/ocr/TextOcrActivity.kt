package com.glassprint.scanner.app.presentation.ocr

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityTextOcrBinding
import com.glassprint.scanner.app.presentation.aidoc.AiDocumentPdfGenerator
import com.glassprint.scanner.app.util.showSavePdfDialog
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.IOException

class TextOcrActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTextOcrBinding

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { loadAndRunOcr(it) }
    }

    private val scannerLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val scanResult = com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            scanResult?.pages?.let { pages ->
                if (pages.isNotEmpty()) {
                    runOcrOnPages(pages.map { it.imageUri })
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTextOcrBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.btnCamera.setOnClickListener { launchCamera() }
        binding.btnGallery.setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        binding.btnChangeImage.setOnClickListener { resetToIdle() }
        binding.btnSavePdf.setOnClickListener { savePdf() }
        binding.btnCopyText.setOnClickListener { copyText() }

        // Launched directly from a finished scan (DocumentScannerActivity) with pages already
        // captured — skip the idle picker screen and run OCR on them right away.
        val scannedUris = intent.getStringArrayListExtra(EXTRA_IMAGE_URIS)?.map { Uri.parse(it) }
        if (!scannedUris.isNullOrEmpty()) {
            runOcrOnPages(scannedUris)
        } else {
            showIdle()
        }

    }

    private fun copyText() {
        val text = binding.etOcrResult.text.toString()
        if (text.isBlank()) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Scanned text", text))
        UiFeedback.show(this, R.string.toast_text_copied, FeedbackKind.SUCCESS)
    }

    private fun launchCamera() {
        val options = com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(20)
            .setResultFormats(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()

        val scanner = com.google.mlkit.vision.documentscanner.GmsDocumentScanning.getClient(options)
        val moduleInstallRequest = com.google.android.gms.common.moduleinstall.ModuleInstallRequest.newBuilder()
            .addApi(scanner)
            .build()

        com.google.android.gms.common.moduleinstall.ModuleInstall.getClient(this).installModules(moduleInstallRequest)
            .addOnSuccessListener {
                scanner.getStartScanIntent(this)
                    .addOnSuccessListener { intentSender ->
                        scannerLauncher.launch(androidx.activity.result.IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("Scanner", "Failed to start scanner", e)
                        UiFeedback.show(this, R.string.msg_scanner_start_failed, FeedbackKind.ERROR)
                    }
            }
            .addOnFailureListener {
                UiFeedback.show(this, R.string.msg_scanner_install_failed, FeedbackKind.ERROR)
            }
    }

    private fun loadAndRunOcr(uri: Uri) {
        runOcrOnPages(listOf(uri))
    }

    private fun runOcrOnPages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        showProcessing()
        binding.ivPreview.setImageURI(uris.first()) // show first page as preview
        
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val allText = StringBuilder()
        var processedCount = 0

        for (uri in uris) {
            val bitmap = try {
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            } catch (_: IOException) { null }

            if (bitmap != null) {
                val image = InputImage.fromBitmap(bitmap, 0)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        allText.append(result.text).append("\n\n")
                    }
                    .addOnCompleteListener {
                        processedCount++
                        if (processedCount == uris.size) {
                            finalizeOcrResult(allText.toString().trim())
                        }
                    }
            } else {
                processedCount++
                if (processedCount == uris.size) {
                    finalizeOcrResult(allText.toString().trim())
                }
            }
        }
    }

    private fun finalizeOcrResult(text: String) {
        if (text.isEmpty()) {
            showIdle()
            UiFeedback.show(this, getString(R.string.ocr_no_text), FeedbackKind.INFO)
        } else {
            binding.etOcrResult.setText(text)
            showResult()
        }
    }

    private fun savePdf() {
        val text = binding.etOcrResult.text.toString().trim()
        if (text.isBlank()) return

        val file = runCatching {
            AiDocumentPdfGenerator.generate(
                context = this,
                title = getString(R.string.ocr_title),
                content = text
            )
        }.getOrElse {
            UiFeedback.show(this, getString(R.string.pdf_generation_failed), FeedbackKind.ERROR)
            return
        }

        showSavePdfDialog(file, "OCR_Document")
    }

    private fun resetToIdle() {
        binding.etOcrResult.setText("")
        showIdle()
    }

    private fun showIdle() {
        binding.ivPreview.visibility = View.GONE
        binding.layoutIdle.visibility = View.VISIBLE
        binding.layoutProcessing.visibility = View.GONE
        binding.layoutResult.visibility = View.GONE
        binding.layoutIdleButtons.visibility = View.VISIBLE
        binding.layoutResultButtons.visibility = View.GONE
    }

    private fun showProcessing() {
        binding.ivPreview.visibility = View.VISIBLE
        binding.layoutIdle.visibility = View.GONE
        binding.layoutProcessing.visibility = View.VISIBLE
        binding.layoutResult.visibility = View.GONE
        binding.layoutIdleButtons.visibility = View.GONE
        binding.layoutResultButtons.visibility = View.GONE
    }

    private fun showResult() {
        binding.ivPreview.visibility = View.VISIBLE
        binding.layoutIdle.visibility = View.GONE
        binding.layoutProcessing.visibility = View.GONE
        binding.layoutResult.visibility = View.VISIBLE
        binding.layoutIdleButtons.visibility = View.GONE
        binding.layoutResultButtons.visibility = View.VISIBLE
    }

    companion object {
        private const val EXTRA_IMAGE_URIS = "extra_image_uris"

        /** Jumps straight to OCR on already-scanned pages — no camera/gallery re-pick needed. */
        fun createIntent(context: Context, imageUris: List<Uri>): Intent =
            Intent(context, TextOcrActivity::class.java).apply {
                putStringArrayListExtra(EXTRA_IMAGE_URIS, ArrayList(imageUris.map { it.toString() }))
            }
    }
}
