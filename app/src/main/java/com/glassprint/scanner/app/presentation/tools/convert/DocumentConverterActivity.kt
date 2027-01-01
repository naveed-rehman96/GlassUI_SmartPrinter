package com.glassprint.scanner.app.presentation.tools.convert

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityDocumentConverterBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.print.PrintActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class DocumentConverterActivity : AppCompatActivity() {

    enum class ConversionMode(
        val title: String,
        val subtitle: String,
        val buttonPickText: String,
        val outputExt: String,
        val historyTag: String,
        val iconRes: Int,
        val mimeTypes: Array<String>
    ) {
        WORD_TO_PDF(
            title = "Word to PDF",
            subtitle = "Select a Word (.docx, .doc, or .txt) document to convert into a print-ready PDF.",
            buttonPickText = "Select Word File",
            outputExt = ".pdf",
            historyTag = "Word to PDF",
            iconRes = R.drawable.ic_tool_word_pdf,
            mimeTypes = arrayOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword",
                "text/plain"
            )
        ),
        EXCEL_TO_PDF(
            title = "Excel to PDF",
            subtitle = "Select an Excel (.xlsx or .csv) spreadsheet to convert into a formatted table PDF.",
            buttonPickText = "Select Excel File",
            outputExt = ".pdf",
            historyTag = "Excel to PDF",
            iconRes = R.drawable.ic_tool_excel_pdf,
            mimeTypes = arrayOf(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values",
                "text/plain"
            )
        ),
        PPT_TO_PDF(
            title = "PPT to PDF",
            subtitle = "Select a PowerPoint (.pptx) presentation to convert each slide into a PDF page.",
            buttonPickText = "Select PPT File",
            outputExt = ".pdf",
            historyTag = "PPT to PDF",
            iconRes = R.drawable.ic_tool_ppt_pdf,
            mimeTypes = arrayOf(
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "application/vnd.ms-powerpoint"
            )
        ),
        PDF_TO_WORD(
            title = "PDF to Word",
            subtitle = "Select a PDF file to extract its pages and text into an editable Word (.docx) document.",
            buttonPickText = "Select PDF File",
            outputExt = ".docx",
            historyTag = "PDF to Word",
            iconRes = R.drawable.ic_tool_word_pdf,
            mimeTypes = arrayOf("application/pdf")
        ),
        PDF_TO_EXCEL(
            title = "PDF to Excel",
            subtitle = "Select a PDF file to extract its rows and tabular text into an Excel (.xlsx) spreadsheet.",
            buttonPickText = "Select PDF File",
            outputExt = ".xlsx",
            historyTag = "PDF to Excel",
            iconRes = R.drawable.ic_tool_excel_pdf,
            mimeTypes = arrayOf("application/pdf")
        ),
        PDF_TO_PPT(
            title = "PDF to PPT",
            subtitle = "Select a PDF file to convert its pages into an editable PowerPoint (.pptx) presentation.",
            buttonPickText = "Select PDF File",
            outputExt = ".pptx",
            historyTag = "PDF to PPT",
            iconRes = R.drawable.ic_tool_ppt_pdf,
            mimeTypes = arrayOf("application/pdf")
        )
    }

    private lateinit var binding: ActivityDocumentConverterBinding
    private lateinit var mode: ConversionMode
    private var cachedInputFile: File? = null
    private var convertedOutputFile: File? = null

    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            handlePickedUri(uri)
        }
    }

    private val requestStoragePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) convertedOutputFile?.let { saveOutputFileToDownloads(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDocumentConverterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val modeName = intent.getStringExtra(EXTRA_MODE) ?: ConversionMode.WORD_TO_PDF.name
        mode = try {
            ConversionMode.valueOf(modeName)
        } catch (_: Exception) {
            ConversionMode.WORD_TO_PDF
        }

        setupUiForMode()
    }

    private fun setupUiForMode() {
        binding.btnBack.setOnClickListener { finish() }

        binding.tvToolbarTitle.text = mode.title
        binding.tvToolHeading.text = mode.title
        binding.tvToolSubtitle.text = mode.subtitle
        binding.ivToolIcon.setImageResource(mode.iconRes)
        binding.btnPickFile.text = mode.buttonPickText

        binding.btnPickFile.setOnClickListener {
            try {
                filePickerLauncher.launch(mode.mimeTypes)
            } catch (_: Exception) {
                filePickerLauncher.launch(arrayOf("*/*"))
            }
        }

        binding.btnConvertNow.setOnClickListener {
            runConversion()
        }

        binding.btnOpenOutput.setOnClickListener {
            convertedOutputFile?.let { openOutputFile(it) }
        }

        binding.btnSaveOutput.setOnClickListener {
            convertedOutputFile?.let { saveOutputFileToDownloads(it) }
        }

        binding.btnShareOutput.setOnClickListener {
            convertedOutputFile?.let { shareOutputFile(it) }
        }

        binding.btnPrintOutput.setOnClickListener {
            convertedOutputFile?.let { file ->
                val previewPdf = getPreviewPdfFile(file)
                if (previewPdf != null && previewPdf.exists()) {
                    startActivity(PdfPreviewActivity.createIntent(this, previewPdf, file.nameWithoutExtension, file.absolutePath))
                }
            }
        }
    }

    private fun handlePickedUri(uri: Uri) {
        lifecycleScope.launch {
            val pair = withContext(Dispatchers.IO) {
                try {
                    val displayName = queryFileName(uri) ?: "document_${System.currentTimeMillis()}"
                    val tempFile = File(cacheDir, displayName)
                    contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    Pair(displayName, tempFile)
                } catch (e: Exception) {
                    null
                }
            }

            if (pair == null || !pair.second.exists()) {
                UiFeedback.show(this@DocumentConverterActivity, R.string.msg_file_read_failed, FeedbackKind.ERROR)
                return@launch
            }

            val (displayName, tempFile) = pair
            cachedInputFile = tempFile
            convertedOutputFile = null
            binding.cardResult.visibility = View.GONE
            binding.cardFileDetails.visibility = View.VISIBLE

            binding.tvSelectedFileName.text = displayName
            binding.tvSelectedFileSize.text = formatFileSize(tempFile.length())

            val baseName = displayName.substringBeforeLast(".")
                .ifBlank { "Converted_${System.currentTimeMillis()}" }
            binding.etOutputName.setText("${baseName}${mode.outputExt}")
        }
    }

    private fun runConversion() {
        val inputFile = cachedInputFile
        if (inputFile == null || !inputFile.exists()) {
            UiFeedback.show(this, R.string.msg_select_file_first, FeedbackKind.WARNING)
            return
        }

        val desiredName = binding.etOutputName.text?.toString()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "${inputFile.nameWithoutExtension}${mode.outputExt}"

        binding.progressConvert.visibility = View.VISIBLE
        binding.btnConvertNow.isEnabled = false
        binding.btnPickFile.isEnabled = false

        lifecycleScope.launch {
            val outFile: File? = withContext(Dispatchers.IO) {
                try {
                    when (mode) {
                        ConversionMode.WORD_TO_PDF ->
                            OfficeToPdfConverter.convertWordToPdf(this@DocumentConverterActivity, inputFile, desiredName)
                        ConversionMode.EXCEL_TO_PDF ->
                            OfficeToPdfConverter.convertExcelToPdf(this@DocumentConverterActivity, inputFile, desiredName)
                        ConversionMode.PPT_TO_PDF ->
                            OfficeToPdfConverter.convertPptToPdf(this@DocumentConverterActivity, inputFile, desiredName)
                        ConversionMode.PDF_TO_WORD ->
                            PdfToOfficeConverter.convertPdfToWord(this@DocumentConverterActivity, inputFile, desiredName)
                        ConversionMode.PDF_TO_EXCEL ->
                            PdfToOfficeConverter.convertPdfToExcel(this@DocumentConverterActivity, inputFile, desiredName)
                        ConversionMode.PDF_TO_PPT ->
                            PdfToOfficeConverter.convertPdfToPpt(this@DocumentConverterActivity, inputFile, desiredName)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                    null
                }
            }

            binding.progressConvert.visibility = View.GONE
            binding.btnConvertNow.isEnabled = true
            binding.btnPickFile.isEnabled = true

            if (outFile != null && outFile.exists()) {
                convertedOutputFile = outFile
                binding.cardResult.visibility = View.VISIBLE
                binding.tvResultFileInfo.text = "${outFile.name} • ${formatFileSize(outFile.length())}"
                binding.btnPrintOutput.visibility = View.VISIBLE
                UiFeedback.show(this@DocumentConverterActivity, R.string.msg_converted_ok, FeedbackKind.SUCCESS)
            } else {
                UiFeedback.show(this@DocumentConverterActivity, R.string.msg_conversion_failed, FeedbackKind.ERROR)
            }
        }
    }

    private fun getPreviewPdfFile(outputFile: File): File? {
        return if (outputFile.extension.equals("pdf", ignoreCase = true)) {
            outputFile
        } else {
            cachedInputFile?.takeIf { it.exists() && it.extension.equals("pdf", ignoreCase = true) }
        }
    }

    private fun openOutputFile(file: File) {
        if (file.extension.equals("pdf", ignoreCase = true)) {
            startActivity(PdfPreviewActivity.createIntent(this, file, file.nameWithoutExtension))
            return
        }
        val previewPdf = getPreviewPdfFile(file)
        if (previewPdf != null && previewPdf.exists()) {
            startActivity(PdfPreviewActivity.createIntent(this, previewPdf, file.nameWithoutExtension, file.absolutePath))
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            val mime = getMimeForExtension(file.extension)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.chooser_open_file, file.name)))
        } catch (_: Exception) {
            UiFeedback.show(this, getString(R.string.msg_no_app_open_file, file.extension), FeedbackKind.WARNING, long = true)
        }
    }

    private fun saveOutputFileToDownloads(file: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { copyFileToDownloads(file) }.getOrNull() }
            UiFeedback.show(
                this@DocumentConverterActivity,
                if (saved != null) R.string.toast_pdf_saved else R.string.toast_pdf_save_failed,
                if (saved != null) FeedbackKind.SUCCESS else FeedbackKind.ERROR
            )
        }
    }

    private fun copyFileToDownloads(file: File): Uri {
        val displayName = file.name
        val mime = getMimeForExtension(file.extension)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create download entry")
            contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("Could not open download stream")
            return uri
        } else {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            dir.mkdirs()
            val dest = File(dir, displayName)
            FileOutputStream(dest).use { out -> file.inputStream().use { it.copyTo(out) } }
            return Uri.fromFile(dest)
        }
    }

    private fun shareOutputFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.provider", file)
            val mime = getMimeForExtension(file.extension)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, getString(R.string.chooser_share_file, file.name)))
        } catch (_: Exception) {
            UiFeedback.show(this, R.string.msg_share_failed, FeedbackKind.ERROR)
        }
    }

    private fun queryFileName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && cursor.moveToFirst()) {
                    cursor.getString(nameIndex)
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatFileSize(bytes: Long): String {
        return when {
            bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
            bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
            else -> "$bytes B"
        }
    }

    companion object {
        private const val EXTRA_MODE = "extra_conversion_mode"

        fun createIntent(context: Context, mode: ConversionMode): Intent {
            return Intent(context, DocumentConverterActivity::class.java).apply {
                putExtra(EXTRA_MODE, mode.name)
            }
        }

        fun getMimeForExtension(ext: String): String {
            return when (ext.lowercase()) {
                "pdf" -> "application/pdf"
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "csv" -> "text/csv"
                else -> "*/*"
            }
        }
    }
}
