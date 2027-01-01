package com.glassprint.scanner.app.presentation.tools.edit

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityReorderPagesBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Collections

class ReorderPagesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityReorderPagesBinding
    private var selectedFile: File? = null
    private val pages = mutableListOf<Pair<Int, Bitmap?>>()
    private lateinit var adapter: ReorderAdapter
    private lateinit var touchHelper: ItemTouchHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityReorderPagesBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.btnSaveReordered.setOnClickListener { saveReordered() }

        adapter = ReorderAdapter(pages) { holder -> touchHelper.startDrag(holder) }
        binding.rvPages.layoutManager = LinearLayoutManager(this)
        binding.rvPages.adapter = adapter

        val callback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = vh.adapterPosition
                val to = target.adapterPosition
                Collections.swap(pages, from, to)
                adapter.notifyItemMoved(from, to)
                return true
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {}
        }
        touchHelper = ItemTouchHelper(callback)
        touchHelper.attachToRecyclerView(binding.rvPages)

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
            data?.data?.let { uri -> selectedFile = uriToFile(uri); loadPages(selectedFile!!) }
        } else if (resultCode != RESULT_OK) finish()
    }

    private fun loadPages(file: File) {
        val dialog = AppProgress.create(this, R.string.dialog_loading_pages)
        dialog.show()
        lifecycleScope.launch {
            val count = withContext(Dispatchers.IO) { PdfToolsHelper.getPageCount(file) }
            pages.clear()
            for (i in 0 until count) pages.add(Pair(i, null))
            adapter.notifyDataSetChanged()
            dialog.dismiss()
            for (i in 0 until count) {
                val bmp = withContext(Dispatchers.IO) { PdfToolsHelper.renderPageThumbnail(file, i, 200) }
                withContext(Dispatchers.Main) { pages[i] = Pair(pages[i].first, bmp); adapter.notifyItemChanged(i) }
            }
        }
    }

    private fun saveReordered() {
        val file = selectedFile ?: return
        val newOrder = pages.map { it.first }
        val dialog = AppProgress.create(this, R.string.dialog_saving)
        dialog.show()
        lifecycleScope.launch {
            try {
                val outName = "Reordered_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) { PdfToolsHelper.reorderPages(this@ReorderPagesActivity, file, newOrder, outName) }
                dialog.dismiss()
                showRenameAndFinish(out)
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@ReorderPagesActivity, e.toUserMessage(this@ReorderPagesActivity), FeedbackKind.ERROR, long = true)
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
        val tmp = File(cacheDir, "reorder_${System.currentTimeMillis()}.pdf")
        contentResolver.openInputStream(uri)?.use { FileOutputStream(tmp).use { o -> it.copyTo(o) } }
        return tmp
    }
}

class ReorderAdapter(
    private val items: MutableList<Pair<Int, Bitmap?>>,
    private val onDragStart: (RecyclerView.ViewHolder) -> Unit
) : RecyclerView.Adapter<ReorderAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val img: ImageView = view.findViewById(R.id.img_page_thumb)
        val tvLabel: TextView = view.findViewById(R.id.tv_page_label)
        val dragHandle: View = view.findViewById(R.id.drag_handle)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_page_reorder, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val (origIdx, bmp) = items[position]
        holder.tvLabel.text = holder.tvLabel.context.getString(R.string.page_number_badge, origIdx + 1)
        holder.img.setImageBitmap(bmp)
        holder.dragHandle.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) onDragStart(holder)
            false
        }
    }
}
