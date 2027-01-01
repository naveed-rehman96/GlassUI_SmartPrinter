package com.glassprint.scanner.app.presentation.tools.convert

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityImageToPdfBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ImageToPdfActivity : AppCompatActivity() {

    private lateinit var binding: ActivityImageToPdfBinding
    private val images = mutableListOf<Pair<Uri, Bitmap>>()
    private lateinit var adapter: ImagesAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityImageToPdfBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }

        adapter = ImagesAdapter(images) { pos -> images.removeAt(pos); adapter.notifyItemRemoved(pos) }
        binding.rvImages.layoutManager = GridLayoutManager(this, 3)
        binding.rvImages.adapter = adapter

        binding.btnAddImages.setOnClickListener {
            pickImages()
        }
        binding.btnConvert.setOnClickListener { convertToPdf() }

    }

    private fun pickImages() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, 101)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 101 && resultCode == RESULT_OK) {
            val clipData = data?.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    loadImage(clipData.getItemAt(i).uri)
                }
            } else {
                data?.data?.let { loadImage(it) }
            }
        }
    }

    private fun loadImage(uri: Uri) {
        contentResolver.openInputStream(uri)?.use { stream ->
            val bmp = BitmapFactory.decodeStream(stream)
            if (bmp != null) {
                images.add(Pair(uri, bmp))
                adapter.notifyItemInserted(images.size - 1)
            }
        }
    }

    private fun convertToPdf() {
        if (images.isEmpty()) {
            UiFeedback.show(this, R.string.toast_select_image, FeedbackKind.WARNING)
            return
        }
        var job: Job? = null
        val dialog = AppProgress.create(this, R.string.converting) { job?.cancel() }
        dialog.show()
        job = lifecycleScope.launch {
            try {
                val bitmaps = images.map { it.second }
                val outName = "Images_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) {
                    PdfToolsHelper.imagesToPdf(this@ImageToPdfActivity, bitmaps, outName) { current, total ->
                        runOnUiThread {
                            dialog.setProgress(current, total, getString(R.string.stage_adding_image, current, total))
                        }
                    }
                }
                dialog.dismiss()
                showRenameAndFinish(out)
            } catch (e: kotlinx.coroutines.CancellationException) {
                dialog.dismiss()
                throw e
            } catch (e: Exception) {
                dialog.dismiss()
                UiFeedback.show(this@ImageToPdfActivity, e.toUserMessage(this@ImageToPdfActivity), FeedbackKind.ERROR, long = true)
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

class ImagesAdapter(
    private val items: MutableList<Pair<Uri, Bitmap>>,
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<ImagesAdapter.VH>() {
    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val img: ImageView = view.findViewById(R.id.img_thumbnail)
        val btnRemove: ImageView = view.findViewById(R.id.btn_remove)
    }
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_selected_image, parent, false))
    override fun getItemCount() = items.size
    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.img.setImageBitmap(items[position].second)
        holder.btnRemove.setOnClickListener { onRemove(position) }
    }
}
