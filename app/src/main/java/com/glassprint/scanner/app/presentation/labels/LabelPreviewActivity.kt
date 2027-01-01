package com.glassprint.scanner.app.presentation.labels

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.Window
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityLabelPreviewBinding
import com.glassprint.scanner.app.databinding.DialogPickModeBinding
import com.glassprint.scanner.app.util.showSavePdfDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class LabelPreviewActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLabelPreviewBinding

    private lateinit var adapter: LabelCellAdapter
    private var pendingCellIndex = -1
    private var labelsPerSheet = 4
    private var shape = "rectangle"

    private val pickMultiple = registerForActivityResult(PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) adapter.fillImages(uris)
    }

    private val pickSameForAll = registerForActivityResult(PickVisualMedia()) { uri ->
        uri?.let { adapter.fillAllWithSame(it) }
    }

    private val pickOne = registerForActivityResult(PickVisualMedia()) { uri ->
        uri?.let { if (pendingCellIndex >= 0) adapter.setImage(pendingCellIndex, it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLabelPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        labelsPerSheet = intent.getIntExtra("labelsPerSheet", 4)
        shape = intent.getStringExtra("shape") ?: "rectangle"

        val cols = columnsFor(labelsPerSheet)
        val cellHeightPx = (cellHeightDpFor(cols) * resources.displayMetrics.density).toInt()

        adapter = LabelCellAdapter(labelsPerSheet, shape, cellHeightPx) { index ->
            pendingCellIndex = index
            pickOne.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }

        binding.rvLabels.layoutManager = GridLayoutManager(this, cols)
        binding.rvLabels.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }

        binding.btnPickAll.setOnClickListener { showPickModeDialog() }

        binding.btnPrintLabels.setOnClickListener {
            val images = adapter.getImages()
            if (images.all { it == null }) {
                UiFeedback.show(this, R.string.toast_add_image_first, FeedbackKind.WARNING)
                return@setOnClickListener
            }
            binding.progressPdf.visibility = View.VISIBLE
            binding.btnPrintLabels.isEnabled = false

            CoroutineScope(Dispatchers.IO).launch {
                val pdfFile = buildPdf(images)
                withContext(Dispatchers.Main) {
                    binding.progressPdf.visibility = View.GONE
                    binding.btnPrintLabels.isEnabled = true
                    if (pdfFile != null) openPdfPreview(pdfFile)
                    else UiFeedback.show(this@LabelPreviewActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun showPickModeDialog() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val dialogBinding = DialogPickModeBinding.inflate(layoutInflater)
        dialog.setContentView(dialogBinding.root)
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88).toInt(),
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        dialogBinding.cardSameImage.setOnClickListener {
            dialog.dismiss()
            pickSameForAll.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        dialogBinding.cardDifferentImages.setOnClickListener {
            dialog.dismiss()
            pickMultiple.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        }
        dialogBinding.btnDialogCancel.setOnClickListener {
            dialog.dismiss()
        }

        dialog.show()
    }

    private fun columnsFor(count: Int) = when (count) {
        2 -> 1
        15, 18 -> 3
        else -> 2
    }

    private fun cellHeightDpFor(cols: Int) = when (cols) {
        1 -> 160f
        2 -> 110f
        else -> 80f
    }

    private fun buildPdf(images: List<Uri?>): File? {
        return try {
            val pageW = 595
            val pageH = 842
            val cols = columnsFor(labelsPerSheet)
            val rows = (labelsPerSheet + cols - 1) / cols
            val cellW = pageW / cols
            val cellH = pageH / rows
            val padding = 4

            val document = PdfDocument()
            val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
            val page = document.startPage(pageInfo)
            val canvas = page.canvas
            canvas.drawColor(Color.WHITE)

            images.forEachIndexed { i, uri ->
                if (uri == null) return@forEachIndexed
                val col = i % cols
                val row = i / cols
                val left = (col * cellW + padding).toFloat()
                val top = (row * cellH + padding).toFloat()
                val right = (col * cellW + cellW - padding).toFloat()
                val bottom = (row * cellH + cellH - padding).toFloat()
                val dest = RectF(left, top, right, bottom)

                val bitmap = loadBitmap(uri) ?: return@forEachIndexed
                canvas.save()
                applyShapeClip(canvas, dest, shape)
                val src = centerCropSrc(bitmap.width, bitmap.height, dest)
                canvas.drawBitmap(bitmap, src, dest, null)
                canvas.restore()
                bitmap.recycle()
            }

            document.finishPage(page)
            val outFile = File(cacheDir, "labels_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { document.writeTo(it) }
            document.close()
            outFile
        } catch (e: Exception) {
            null
        }
    }

    private fun applyShapeClip(canvas: Canvas, rect: RectF, shape: String) {
        val path = Path()
        when (shape) {
            "circle", "ellipse" -> path.addOval(rect, Path.Direction.CW)
            "square" -> {
                val size = minOf(rect.width(), rect.height())
                val cx = rect.centerX(); val cy = rect.centerY()
                path.addRect(
                    RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2),
                    Path.Direction.CW
                )
            }
            else -> path.addRect(rect, Path.Direction.CW)
        }
        canvas.clipPath(path)
    }

    private fun centerCropSrc(bw: Int, bh: Int, dest: RectF): Rect {
        val dw = dest.width(); val dh = dest.height()
        val scale = maxOf(dw / bw, dh / bh)
        val scaledW = bw * scale; val scaledH = bh * scale
        val srcLeft = ((scaledW - dw) / 2f / scale).toInt()
        val srcTop = ((scaledH - dh) / 2f / scale).toInt()
        val srcRight = (srcLeft + dw / scale).toInt().coerceAtMost(bw)
        val srcBottom = (srcTop + dh / scale).toInt().coerceAtMost(bh)
        return Rect(srcLeft, srcTop, srcRight, srcBottom)
    }

    private fun loadBitmap(uri: Uri): Bitmap? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, 800, 800)
            opts.inJustDecodeBounds = false
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            null
        }
    }

    private fun calcSampleSize(w: Int, h: Int, maxW: Int, maxH: Int): Int {
        var size = 1
        while (w / size > maxW || h / size > maxH) size *= 2
        return size
    }

    private fun openPdfPreview(file: File) {
        showSavePdfDialog(file, getString(R.string.labels))
    }
}
