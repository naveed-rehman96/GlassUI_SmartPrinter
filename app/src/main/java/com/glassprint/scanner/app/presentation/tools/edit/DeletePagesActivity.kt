package com.glassprint.scanner.app.presentation.tools.edit

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.AppDialog
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityDeletePagesBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class DeletePagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDeletePagesBinding
    private var selectedFile: File? = null
    private lateinit var adapter: PageThumbnailAdapter
    private val pages = mutableListOf<PageItem>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDeletePagesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnReset.setOnClickListener { adapter.resetAll() }

        adapter = PageThumbnailAdapter(pages) { pos -> adapter.toggleDeletion(pos) }
        binding.rvPages.layoutManager = GridLayoutManager(this, 3)
        binding.rvPages.adapter = adapter

        binding.btnConfirmSave.setOnClickListener {
            confirmAndSave()
        }

        pickPdf()
    }

    private fun pickPdf() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf"
        }, 101)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101 && resultCode == RESULT_OK) {
            data?.data?.let { uri ->
                val file = uriToFile(uri)
                selectedFile = file
                loadPages(file)
            }
        } else if (resultCode != RESULT_OK) finish()
    }

    private fun loadPages(file: File) {
        val dialog = AppProgress.create(this, R.string.dialog_loading_pages)
        dialog.show()
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { PdfToolsHelper.getPageCount(file) }
            if (count == 0) { dialog.dismiss(); UiFeedback.show(this@DeletePagesActivity, R.string.toast_pdf_read_failed, FeedbackKind.ERROR); return@launch }
            pages.clear()
            for (i in 0 until count) pages.add(PageItem(i, null))
            adapter.notifyDataSetChanged()
            dialog.dismiss()
            for (i in 0 until count) {
                val bmp = withContext(Dispatchers.IO) { PdfToolsHelper.renderPageThumbnail(file, i, 300) }
                if (bmp != null) {
                    withContext(Dispatchers.Main) { adapter.updateBitmap(i, bmp) }
                }
            }
        }
    }

    private fun confirmAndSave() {
        val marked = adapter.getMarkedIndices()
        if (marked.isEmpty()) {
            UiFeedback.show(this, R.string.no_pages_to_delete, FeedbackKind.WARNING)
            return
        }
        val file = selectedFile ?: return
        val remaining = PdfToolsHelper.getPageCount(file) - marked.size
        if (remaining <= 0) {
            UiFeedback.show(this, R.string.toast_cannot_delete_all, FeedbackKind.ERROR)
            return
        }
        AppDialog.with(this)
            .kind(FeedbackKind.WARNING)
            .icon(R.drawable.ic_fb_delete)
            .title(getString(R.string.dialog_delete_pages_title, marked.size))
            .message(R.string.dialog_delete_pages_msg)
            .primary(R.string.btn_delete, destructive = true) { doDelete(file, marked) }
            .secondary(R.string.btn_cancel)
            .show()
    }

    private fun doDelete(file: File, toDelete: Set<Int>) {
        val dialog = AppProgress.create(this, R.string.dialog_saving)
        dialog.show()
        lifecycleScope.launch {
            try {
                val outName = "Deleted_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) { PdfToolsHelper.deletePages(this@DeletePagesActivity, file, toDelete, outName) }
                dialog.dismiss()
                showRenameAndFinish(out)
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@DeletePagesActivity, e.toUserMessage(this@DeletePagesActivity), FeedbackKind.ERROR, long = true)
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

    private fun uriToFile(uri: Uri): File {
        val tmp = File(cacheDir, "del_pages_${System.currentTimeMillis()}.pdf")
        contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(tmp).use { input.copyTo(it) } }
        return tmp
    }
}
