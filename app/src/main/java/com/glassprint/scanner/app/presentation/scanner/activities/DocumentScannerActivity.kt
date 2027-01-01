package com.glassprint.scanner.app.presentation.scanner.activities

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.Activity
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityDocumentScannerBinding
import com.glassprint.scanner.app.presentation.home.HomeRecentAdapter
import com.glassprint.scanner.app.presentation.ocr.TextOcrActivity
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_JPEG
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.RESULT_FORMAT_PDF
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions.SCANNER_MODE_FULL
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class DocumentScannerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDocumentScannerBinding
    private lateinit var historyAdapter: HomeRecentAdapter

    private val scannerLauncher = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            val pdfUri = scanResult?.pdf?.uri
            val pageUris = scanResult?.pages?.map { it.imageUri } ?: emptyList()
            if (pdfUri != null) {
                showScanCompleteDialog(pdfUri, pageUris)
            } else {
                UiFeedback.show(this, R.string.msg_scan_cancelled, FeedbackKind.ERROR)
            }
        }
    }

    /** Lets the user go straight to print preview, or read the scan's text via OCR instead. */
    private fun showScanCompleteDialog(pdfUri: Uri, pageUris: List<Uri>) {
        if (pageUris.isEmpty()) {
            openPdfFromUri(pdfUri)
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.scan_dialog_title)
            .setItems(arrayOf(getString(R.string.scan_action_view_pdf), getString(R.string.scan_action_extract_text))) { _, index ->
                if (index == 0) {
                    openPdfFromUri(pdfUri)
                } else {
                    startActivity(TextOcrActivity.createIntent(this, pageUris))
                }
            }
            .show()
    }

    private val pickPdf = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { openPdfFromUri(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDocumentScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupTabs()
        setupClickListeners()
        setupHistoryRecycler()
    }

    override fun onResume() {
        super.onResume()
        refreshHistory()
    }

    private fun setupTabs() {
        binding.tabScanner.setOnClickListener {
            selectTab(isScanner = true)
        }

        binding.tabHistory.setOnClickListener {
            selectTab(isScanner = false)
            refreshHistory()
        }
    }

    private fun selectTab(isScanner: Boolean) {
        binding.layoutScanner.visibility = if (isScanner) View.VISIBLE else View.GONE
        binding.layoutHistory.visibility = if (isScanner) View.GONE else View.VISIBLE

        val activeBg = android.content.res.ColorStateList.valueOf(getColor(R.color.colorPrimaryDark))
        val inactiveBg = android.content.res.ColorStateList.valueOf(Color.TRANSPARENT)
        val activeFg = Color.WHITE
        val inactiveFg = getColor(R.color.colorTextSecondary)

        binding.tabScanner.apply {
            backgroundTintList = if (isScanner) activeBg else inactiveBg
            setTextColor(if (isScanner) activeFg else inactiveFg)
            iconTint = android.content.res.ColorStateList.valueOf(if (isScanner) activeFg else inactiveFg)
        }

        binding.tabHistory.apply {
            backgroundTintList = if (!isScanner) activeBg else inactiveBg
            setTextColor(if (!isScanner) activeFg else inactiveFg)
            iconTint = android.content.res.ColorStateList.valueOf(if (!isScanner) activeFg else inactiveFg)
        }
    }

    private fun setupClickListeners() {
        binding.btnBack.setOnClickListener { finish() }

        binding.btnStartScan.setOnClickListener {
            startMlKitScanner()
        }
    }

    private fun setupHistoryRecycler() {
        historyAdapter = HomeRecentAdapter { file ->
            startActivity(PdfPreviewActivity.createIntent(this, file, file.nameWithoutExtension))
        }
        binding.rvHistory.apply {
            adapter = historyAdapter
        }
    }

    private fun refreshHistory() {
        lifecycleScope.launch {
            val recent = withContext(Dispatchers.IO) {
                val filesDir = filesDir
                listOf("scanned_pdfs", "pdf_tools_output")
                    .flatMap { dir ->
                        File(filesDir, dir)
                            .listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
                            ?.toList() ?: emptyList()
                    }
                    .sortedByDescending { it.lastModified() }
            }
            historyAdapter.submitList(recent)
            binding.rvHistory.visibility = if (recent.isEmpty()) View.GONE else View.VISIBLE
            binding.tvNoHistory.visibility = if (recent.isEmpty()) View.VISIBLE else View.GONE
        }
    }

    private fun startMlKitScanner() {
        val options = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true)
            .setPageLimit(100)
            .setResultFormats(RESULT_FORMAT_JPEG, RESULT_FORMAT_PDF)
            .setScannerMode(SCANNER_MODE_FULL)
            .build()

        val scanner = GmsDocumentScanning.getClient(options)
        
        // Ensure module is installed before launching to prevent delay for user
        val moduleInstallRequest = ModuleInstallRequest.newBuilder()
            .addApi(scanner)
            .build()
            
        ModuleInstall.getClient(this).installModules(moduleInstallRequest)
            .addOnSuccessListener {
                scanner.getStartScanIntent(this@DocumentScannerActivity)
                    .addOnSuccessListener { intentSender ->
                        scannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                    }
                    .addOnFailureListener { e ->
                        android.util.Log.e("Scanner", "Failed to start scanner", e)
                        UiFeedback.show(this, R.string.msg_scanner_start_failed, FeedbackKind.ERROR)
                    }
            }
            .addOnFailureListener {
                UiFeedback.show(this@DocumentScannerActivity, R.string.msg_scanner_install_failed, FeedbackKind.ERROR)
            }
    }

    private fun openPdfFromUri(uri: Uri) {
        lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val cursor = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    val name = cursor?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }?.takeIf { it.endsWith(".pdf", ignoreCase = true) } ?: "scanned_document_${System.currentTimeMillis()}.pdf"

                    val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
                    var dest = File(dir, name)
                    var n = 1
                    while (dest.exists()) {
                        dest = File(dir, "${name.removeSuffix(".pdf")} ($n).pdf")
                        n++
                    }
                    contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    dest
                }.getOrNull()
            }
            if (file != null) {
                startActivity(PdfPreviewActivity.createIntent(this@DocumentScannerActivity, file, file.nameWithoutExtension))
            } else {
                UiFeedback.show(this@DocumentScannerActivity, getString(R.string.toast_pdf_read_failed), FeedbackKind.ERROR)
            }
        }
    }
}
