package com.glassprint.scanner.app.presentation.tools.convert

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityQrToPdfBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanIntentResult
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class QrToPdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityQrToPdfBinding

    private val qrScanner = registerForActivityResult(ScanContract()) { result: ScanIntentResult ->
        result.contents?.let { text ->
            binding.etScannedText.setText(text)
        } ?: run {
            if (binding.etScannedText.text.isBlank()) {
                UiFeedback.show(this, R.string.toast_no_qr_scanned, FeedbackKind.INFO)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityQrToPdfBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }

        binding.btnScanQr.setOnClickListener {
            val options = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setPrompt(getString(R.string.qr_scan_prompt))
                setBeepEnabled(false)
                setOrientationLocked(false)
            }
            qrScanner.launch(options)
        }

        binding.btnGeneratePdf.setOnClickListener { generatePdf() }
    }

    private fun generatePdf() {
        val text = binding.etScannedText.text.toString().trim()
        if (text.isEmpty()) {
            UiFeedback.show(this, R.string.toast_scan_qr_first, FeedbackKind.WARNING)
            return
        }
        val dialog = AppProgress.create(this, R.string.dialog_generating_pdf)
        dialog.show()
        lifecycleScope.launch {
            try {
                val outName = "QR_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) {
                    PdfToolsHelper.textToPdf(this@QrToPdfActivity, "${getString(R.string.qr_code_content_prefix)}\n\n$text", outName)
                }
                dialog.dismiss()
                showRenameAndFinish(out)
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@QrToPdfActivity, e.toUserMessage(this@QrToPdfActivity), FeedbackKind.ERROR, long = true)
            }
        }
    }

    private fun showRenameAndFinish(file: File) {
        val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
        val et = view.findViewById<android.widget.EditText>(R.id.et_file_name)
        et.setText(file.nameWithoutExtension)
        et.setSelection(file.nameWithoutExtension.length)
        val dlg = AlertDialog.Builder(this).setView(view).setCancelable(false).create()
        view.findViewById<android.widget.Button>(R.id.btn_dismiss).setOnClickListener {
            dlg.dismiss()
            startActivity(PdfPreviewActivity.createIntent(this, file, file.nameWithoutExtension))
            finish()
        }
        view.findViewById<android.widget.Button>(R.id.btn_rename).setOnClickListener {
            val n = et.text.toString().trim()
            val finalFile = if (n.isNotEmpty()) {
                val r = File(file.parent, "$n.pdf")
                if (file.renameTo(r)) r else file
            } else {
                file
            }
            dlg.dismiss()
            startActivity(PdfPreviewActivity.createIntent(this, finalFile, finalFile.nameWithoutExtension))
            finish()
        }
        dlg.show()
    }
}
