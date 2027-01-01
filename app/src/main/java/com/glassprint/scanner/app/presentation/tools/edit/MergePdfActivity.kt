package com.glassprint.scanner.app.presentation.tools.edit

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityMergePdfBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class MergePdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMergePdfBinding
    private val pdfFiles = mutableListOf<Pair<String, File>>()
    private lateinit var adapter: SelectedPdfAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMergePdfBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        adapter = SelectedPdfAdapter(pdfFiles) { pos -> pdfFiles.removeAt(pos); adapter.notifyItemRemoved(pos) }
        binding.rvPdfList.layoutManager = LinearLayoutManager(this)
        binding.rvPdfList.adapter = adapter
        binding.btnAddPdf.setOnClickListener { pickPdf() }
        binding.btnMerge.setOnClickListener {
            mergePdfs()
        }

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
                val name = getFileName(uri)
                val file = uriToFile(uri, name)
                pdfFiles.add(Pair(name, file))
                adapter.notifyItemInserted(pdfFiles.size - 1)
            }
        }
    }

    private fun mergePdfs() {
        if (pdfFiles.size < 2) {
            UiFeedback.show(this, R.string.toast_select_two_pdfs, FeedbackKind.WARNING)
            return
        }
        val dialog = AppProgress.create(this, R.string.merging_pdfs)
        dialog.show()
        lifecycleScope.launch {
            try {
                val outName = "Merged_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) {
                    PdfToolsHelper.mergePdfs(this@MergePdfActivity, pdfFiles.map { it.second }, outName)
                }
                dialog.dismiss()
                showRenameAndFinish(out)
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@MergePdfActivity, e.toUserMessage(this@MergePdfActivity), FeedbackKind.ERROR, long = true)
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

    private fun getFileName(uri: Uri): String {
        var name = "document.pdf"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && idx >= 0) name = cursor.getString(idx)
        }
        return name
    }

    private fun uriToFile(uri: Uri, name: String): File {
        val tmp = File(cacheDir, "merge_${System.currentTimeMillis()}_$name")
        contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(tmp).use { input.copyTo(it) } }
        return tmp
    }

}

class SelectedPdfAdapter(
    private val items: MutableList<Pair<String, File>>,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<SelectedPdfAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tv_pdf_name)
        val btnRemove: ImageView = view.findViewById(R.id.btn_remove_pdf)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_selected_pdf, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.tvName.text = items[position].first
        holder.btnRemove.setOnClickListener { onRemove(position) }
    }
}
