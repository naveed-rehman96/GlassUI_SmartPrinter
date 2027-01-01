package com.glassprint.scanner.app.presentation.scanner.activities

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityScannedPagesBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.scanner.tensor.ScanSessionManager
import com.glassprint.scanner.app.presentation.scanner.adapters.ScannedPagesAdapter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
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

/**
 * Shows all pages captured in the current scan session as a 2-column grid.
 *
 * "Add More" finishes this activity and returns to [DocumentScannerActivity]
 * (which is below on the back stack) so the user can scan more pages without
 * losing the existing session.
 *
 * "Save as PDF"    — merges all pages into a single multi-page PDF via PDFBox.
 * "Save as Images" — copies each JPEG to Pictures/Glass Print.
 *
 * Tapping a page opens [ScanCropActivity] to view/export it individually.
 */
class ScannedPagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScannedPagesBinding
    private lateinit var adapter: ScannedPagesAdapter
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityScannedPagesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupRecyclerView()
        setupButtons()
        refreshGrid()
    }

    override fun onResume() {
        super.onResume()
        refreshGrid()
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    // ── UI setup ──────────────────────────────────────────────────────────────

    private fun setupRecyclerView() {
        adapter = ScannedPagesAdapter(
            scope = scope,
            onDelete = { index -> deletePage(index) },
            onPageClick = { index, path ->
                startActivity(EditPageActivity.createIntent(this, path, index))
            }
        )
        binding.rvPages.layoutManager = GridLayoutManager(this, 2)
        binding.rvPages.adapter = adapter
    }

    private fun setupButtons() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnAddMore.setOnClickListener { finish() }

        binding.btnSavePdf.setOnClickListener { exportPdf() }
        binding.btnSaveImages.setOnClickListener { exportImages() }
        binding.btnConvertPdf.setOnClickListener { convertAndOpenPrintScreen() }
    }

    // ── Data ─────────────────────────────────────────────────────────────────

    private fun refreshGrid() {
        val pages = ScanSessionManager.getPages()
        adapter.submitList(pages)
        val n = pages.size
        binding.tvPageCount.text = if (n == 1) getString(R.string.page_count_one) else getString(R.string.page_count_plural, n)
    }

    private fun deletePage(index: Int) {
        ScanSessionManager.removePage(index)
        refreshGrid()
        if (ScanSessionManager.isEmpty) finish()
    }

    // ── Export: multi-page PDF ────────────────────────────────────────────────

    private fun exportPdf() {
        val paths = ScanSessionManager.getPages()
        if (paths.isEmpty()) return

        setExportUiEnabled(false)

        scope.launch {
            val pdfFile = withContext(Dispatchers.IO) { buildMultiPagePdf(paths) }
            setExportUiEnabled(true)

            if (pdfFile != null) {
                showRenamePdfDialog(pdfFile)
            } else {
                UiFeedback.show(this@ScannedPagesActivity, getString(R.string.scanner_pdf_failed), FeedbackKind.ERROR)
            }
        }
    }

    private fun buildMultiPagePdf(paths: List<String>): File? = runCatching {
        PDFBoxResourceLoader.init(applicationContext)
        val doc = PDDocument()

        for (path in paths) {
            val bmp = BitmapFactory.decodeFile(path) ?: continue
            val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
            val page = PDPage(PDRectangle(w, h))
            doc.addPage(page)

            val jpeg = ByteArrayOutputStream()
                .also { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                .toByteArray()
            bmp.recycle()

            val pdImage = JPEGFactory.createFromByteArray(doc, jpeg)
            PDPageContentStream(doc, page).use { it.drawImage(pdImage, 0f, 0f, w, h) }
        }

        val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
        val out = File(dir, "ScannedDocument_${System.currentTimeMillis()}.pdf")
        doc.save(out)
        doc.close()
        out
    }.getOrNull()

    /** "Convert to PDF": same merge as [exportPdf] but skips the rename dialog and goes
     *  straight to the print screen (PdfPreviewActivity) where the user can save/share/print. */
    private fun convertAndOpenPrintScreen() {
        val paths = ScanSessionManager.getPages()
        if (paths.isEmpty()) return

        setExportUiEnabled(false)

        scope.launch {
            val pdfFile = withContext(Dispatchers.IO) { buildMultiPagePdf(paths) }
            setExportUiEnabled(true)

            if (pdfFile != null) {
                val dir = File(filesDir, "scanned_pdfs").also { it.mkdirs() }
                val named = File(dir, "ScannedDocument_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())}.pdf")
                val finalFile = if (pdfFile.renameTo(named)) named else pdfFile
                startActivity(PdfPreviewActivity.createIntent(this@ScannedPagesActivity, finalFile, finalFile.nameWithoutExtension))
            } else {
                UiFeedback.show(this@ScannedPagesActivity, getString(R.string.scanner_pdf_failed), FeedbackKind.ERROR)
            }
        }
    }

    private fun showRenamePdfDialog(file: File) {
        val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
        val et = view.findViewById<EditText>(R.id.et_file_name)
        val defaultName = "ScannedDocument_${SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())}"
        et.setText(defaultName)
        et.setSelection(defaultName.length)
        val dlg = AlertDialog.Builder(this).setView(view).setCancelable(false).create()
        view.findViewById<Button>(R.id.btn_dismiss).setOnClickListener {
            file.delete()
            dlg.dismiss()
        }
        view.findViewById<Button>(R.id.btn_rename).setOnClickListener {
            val name = et.text.toString().trim()
            val finalFile = if (name.isNotEmpty()) {
                val renamed = File(file.parent, "$name.pdf")
                file.renameTo(renamed)
                renamed
            } else {
                file
            }
            dlg.dismiss()
            startActivity(PdfPreviewActivity.createIntent(this, finalFile, finalFile.nameWithoutExtension))
        }
        dlg.show()
    }

    // ── Export: individual images ─────────────────────────────────────────────

    private fun exportImages() {
        val paths = ScanSessionManager.getPages()
        if (paths.isEmpty()) return

        setExportUiEnabled(false)

        scope.launch {
            val savedCount = withContext(Dispatchers.IO) { saveAllImages(paths) }
            setExportUiEnabled(true)

            val msg = if (savedCount > 0)
                getString(R.string.scan_saved_images, savedCount)
            else
                getString(R.string.error_processing)
            UiFeedback.show(this@ScannedPagesActivity, msg, if (savedCount > 0) FeedbackKind.SUCCESS else FeedbackKind.ERROR)
        }
    }

    private fun saveAllImages(paths: List<String>): Int {
        val dir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: cacheDir
        val ts = System.currentTimeMillis()
        var count = 0
        for ((i, path) in paths.withIndex()) {
            runCatching {
                val src = File(path)
                val dst = File(dir, "ScannedPage_${i + 1}_$ts.jpg")
                src.copyTo(dst, overwrite = true)
                count++
            }
        }
        return count
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun setExportUiEnabled(enabled: Boolean) {
        binding.btnSavePdf.isEnabled = enabled
        binding.btnSaveImages.isEnabled = enabled
        binding.btnConvertPdf.isEnabled = enabled
        binding.btnAddMore.isEnabled = enabled
        binding.progressBar.visibility = if (enabled) View.GONE else View.VISIBLE
    }
}
