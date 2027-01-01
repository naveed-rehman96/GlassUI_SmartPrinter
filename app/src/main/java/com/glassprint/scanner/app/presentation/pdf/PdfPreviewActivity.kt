package com.glassprint.scanner.app.presentation.pdf

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPdfPreviewBinding
import com.glassprint.scanner.app.presentation.pdfedit.PdfEditorActivity
import com.glassprint.scanner.app.presentation.printer.IppClient
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.presentation.printer.PrinterRepository
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.ScreenUtil
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class PdfPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPdfPreviewBinding
    private var pdfFile: File? = null
    private var exportFile: File? = null
    private var jobName: String = "Document"
    private var goHomeWhenDone = true

    /** Back and the toolbar arrow: Home after a create/edit flow, otherwise just close. */
    private fun leave() {
        if (goHomeWhenDone) {
            startActivity(MainActivity.homeIntent(this))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        } else {
            finish()
        }
    }

    private val editLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        // The editor saved over this file: show the new version.
        if (result.resultCode == RESULT_OK) {
            pdfFile?.let { pdf ->
                loadPreview(pdf)
                reconvertExportFileIfNeeded(pdf)
            }
        }
    }

    private val requestStoragePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) savePdfToDownloads() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityPdfPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        jobName = intent.getStringExtra(EXTRA_JOB_NAME) ?: "Document"
        goHomeWhenDone = intent.getBooleanExtra(EXTRA_GO_HOME, true)
        val path = intent.getStringExtra(EXTRA_PDF_PATH)
        val exportPath = intent.getStringExtra(EXTRA_EXPORT_PATH)
        if (exportPath != null) {
            exportFile = File(exportPath).takeIf { it.exists() }
        }

        binding.btnBack.setOnClickListener { leave() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
        })

        binding.btnEditPdf.setOnClickListener {
            pdfFile?.let { editLauncher.launch(PdfEditorActivity.createIntent(this, it)) }
        }

        binding.btnSavePdf.setOnClickListener {
            savePdfToDownloads()
        }

        binding.btnSharePdf.setOnClickListener {
            sharePdf()
        }

        binding.btnPrintPdf.setOnClickListener {
            printFiles()
        }

        if (path != null) {
            val file = File(path)
            if (file.exists()) {
                pdfFile = file
                loadPreview(file)
            } else {
                UiFeedback.show(this, R.string.toast_pdf_not_found, FeedbackKind.ERROR)
            }
        }
    }

    private fun printFiles() {
        pdfFile?.let { PrintCoordinator.print(this, it, jobName) }
            ?: UiFeedback.show(this, R.string.toast_no_pdf_available, FeedbackKind.INFO)

    }

    private fun loadPreview(file: File) {
        binding.progressLoading.visibility = View.VISIBLE
        binding.rvPages.visibility = View.GONE
        binding.btnPrintPdf.isEnabled = false
        binding.btnSavePdf.isEnabled = false
        binding.btnEditPdf.isEnabled = false
        binding.btnSharePdf.isEnabled = false

        CoroutineScope(Dispatchers.IO).launch {
            val pages = renderPages(file)
            withContext(Dispatchers.Main) {
                binding.progressLoading.visibility = View.GONE
                if (pages.isNotEmpty()) {
                    binding.tvPageCount.text = if (pages.size == 1) getString(R.string.page_count_one) else getString(R.string.page_count_plural, pages.size)
                    binding.rvPages.layoutManager = GridLayoutManager(this@PdfPreviewActivity, ScreenUtil.spanCount(this@PdfPreviewActivity, 480))
                    binding.rvPages.adapter = PdfPageAdapter(pages)
                    binding.rvPages.visibility = View.VISIBLE
                }
                binding.btnPrintPdf.isEnabled = true
                binding.btnSavePdf.isEnabled = true
                binding.btnEditPdf.isEnabled = true
                binding.btnSharePdf.isEnabled = true
                if (pages.isEmpty()) {
                    UiFeedback.show(this@PdfPreviewActivity, R.string.toast_pdf_render_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun reconvertExportFileIfNeeded(sourcePdf: File) {
        val currentExport = exportFile ?: return
        lifecycleScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    when (currentExport.extension.lowercase()) {
                        "docx" -> com.glassprint.scanner.app.presentation.tools.convert.PdfToOfficeConverter.convertPdfToWord(
                            this@PdfPreviewActivity, sourcePdf, currentExport.name
                        )
                        "xlsx" -> com.glassprint.scanner.app.presentation.tools.convert.PdfToOfficeConverter.convertPdfToExcel(
                            this@PdfPreviewActivity, sourcePdf, currentExport.name
                        )
                        "pptx" -> com.glassprint.scanner.app.presentation.tools.convert.PdfToOfficeConverter.convertPdfToPpt(
                            this@PdfPreviewActivity, sourcePdf, currentExport.name
                        )
                        else -> null
                    }
                }.getOrNull()?.let { exportFile = it }
            }
        }
    }

    /** Copies the PDF (or converted Office document) into the public Downloads folder so it's reachable outside the app. */
    private fun savePdfToDownloads() {
        val file = exportFile ?: pdfFile ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestStoragePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { copyToDownloads(file) }.getOrNull() }
            UiFeedback.show(
                this@PdfPreviewActivity,
                if (saved != null) R.string.toast_pdf_saved else R.string.toast_pdf_save_failed,
                if (saved != null) FeedbackKind.SUCCESS else FeedbackKind.ERROR
            )
        }
    }

    private fun copyToDownloads(file: File): Uri {
        val ext = file.extension.ifBlank { "pdf" }
        val displayName = "${file.nameWithoutExtension}.$ext"
        val mime = com.glassprint.scanner.app.presentation.tools.convert.DocumentConverterActivity.getMimeForExtension(ext)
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

    private fun sharePdf() {
        val file = exportFile ?: pdfFile ?: return
        val ext = file.extension.ifBlank { "pdf" }
        val mime = com.glassprint.scanner.app.presentation.tools.convert.DocumentConverterActivity.getMimeForExtension(ext)
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.provider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, jobName))
        } catch (e: Exception) {
            UiFeedback.show(this, R.string.toast_pdf_share_failed, FeedbackKind.ERROR)
        }
    }

    private fun renderPages(file: File): List<Bitmap> {
        val bitmaps = mutableListOf<Bitmap>()
        try {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            val pageWidthPx = resources.displayMetrics.widthPixels - 48

            for (i in 0 until renderer.pageCount) {
                val page = renderer.openPage(i)
                val ratio = page.height.toFloat() / page.width.toFloat()
                val bitmap = Bitmap.createBitmap(pageWidthPx, (pageWidthPx * ratio).toInt(), Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                bitmaps.add(bitmap)
            }

            renderer.close()
            fd.close()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return bitmaps
    }

    companion object {
        private const val EXTRA_PDF_PATH = "extra_pdf_path"
        private const val EXTRA_JOB_NAME = "extra_job_name"
        private const val EXTRA_EXPORT_PATH = "extra_export_path"

        private const val EXTRA_GO_HOME = "extra_go_home"

        /**
         * [goHome] is true for a document that was just created: leaving this screen ends the
         * flow at Home. Pass false when it only opens a saved file, so
         * Back returns to the list it came from.
         */
        fun createIntent(
            context: Context,
            pdfFile: File,
            jobName: String = "Document",
            exportFilePath: String? = null,
            goHome: Boolean = true
        ): Intent =
            Intent(context, PdfPreviewActivity::class.java).apply {
                putExtra(EXTRA_PDF_PATH, pdfFile.absolutePath)
                putExtra(EXTRA_JOB_NAME, jobName)
                putExtra(EXTRA_GO_HOME, goHome)
                if (exportFilePath != null) {
                    putExtra(EXTRA_EXPORT_PATH, exportFilePath)
                }
            }
    }

    /** Shows whether the saved printer is reachable, or that system print will be used. */
    private fun refreshPrinterStatus() {
        val printer = PrinterRepository.load(this)
        val tv = binding.tvPrinterStatus
        tv.visibility = View.VISIBLE
        if (printer == null) {
            tv.setText(R.string.print_status_none)
            return
        }
        tv.setText(R.string.print_status_checking)
        lifecycleScope.launch {
            val reachable = IppClient.isReachable(printer.host, printer.port)
            tv.text = getString(
                if (reachable) R.string.print_status_connected else R.string.print_status_offline,
                printer.name
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPrinterStatus()
    }
}
