package com.glassprint.scanner.app.presentation.tools.edit

import com.glassprint.scanner.app.util.ui.AppProgress
import com.glassprint.scanner.app.util.toUserMessage
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.widget.RadioButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityAddPageNumberBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class AddPageNumberActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAddPageNumberBinding
    private var selectedPdfFile: File? = null

    private var fontType   = 0
    private var fontStyle  = 0
    private var fontSize   = 30f
    private var textFormat = 0    // 0 = "1",  1 = "1 / 5"

    // 0-5: row = alignment/3 (0=Top, 1=Bottom), col = alignment%3 (0=Left, 1=Center, 2=Right)
    private var alignment = 4     // default: Bottom Center
    private var vertAdj   = 0f
    private var horizAdj  = 0f

    // Drag override: absolute PDF coords (pts, Y from bottom). null = use alignment.
    private var dragPdfX: Float? = null
    private var dragPdfY: Float? = null

    private val A4_W = 595f
    private val A4_H = 842f

    private val alignmentLabels get() = arrayOf(
        getString(R.string.pos_top_left), getString(R.string.pos_top_center), getString(R.string.pos_top_right),
        getString(R.string.pos_bottom_left), getString(R.string.pos_bottom_center), getString(R.string.pos_bottom_right)
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAddPageNumberBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.btnBack.setOnClickListener { finish() }
        binding.tvAlignmentValue.text = alignmentLabels[alignment]

        pickPdf()

        binding.rowTextFormat.setOnClickListener {
            val formats = arrayOf(getString(R.string.insert_only_page_number), getString(R.string.page_x_of_y))
            AlertDialog.Builder(this).setTitle(R.string.text_format)
                .setItems(formats) { _, w ->
                    textFormat = w
                    binding.tvTextFormatValue.text = formats[w]
                    updatePreview()
                }.show()
        }

        binding.rowFontType.setOnClickListener {
            val fonts = arrayOf(getString(R.string.font_helvetica), getString(R.string.font_times), getString(R.string.font_courier))
            AlertDialog.Builder(this).setTitle(R.string.font_type)
                .setItems(fonts) { _, w ->
                    fontType = w
                    binding.tvFontTypeValue.text = fonts[w]
                    updatePreview()
                }.show()
        }

        binding.rowFontSize.setOnClickListener {
            val sizes = arrayOf("10", "14", "18", "24", "30", "36", "48", "60")
            AlertDialog.Builder(this).setTitle(R.string.font_size).setItems(sizes) { _, w ->
                fontSize = sizes[w].toFloat()
                binding.tvFontSizeValue.text = sizes[w]
                updatePreview()
            }.show()
        }

        binding.rowFontStyle.setOnClickListener {
            val styles = arrayOf(getString(R.string.style_regular), getString(R.string.style_bold), getString(R.string.style_italic))
            AlertDialog.Builder(this).setTitle(R.string.font_style)
                .setItems(styles) { _, w ->
                    fontStyle = w
                    binding.tvFontStyleValue.text = styles[w]
                    updatePreview()
                }.show()
        }

        binding.rowAlignment.setOnClickListener { showAlignmentDialog() }

        binding.rowVerticalAdj.setOnClickListener {
            showAdjDialog(getString(R.string.vertical_adjustment), vertAdj) { v ->
                vertAdj = v
                binding.tvVerticalAdjValue.text = "${v.toInt()}"
                updatePreview()
            }
        }
        binding.rowHorizontalAdj.setOnClickListener {
            showAdjDialog(getString(R.string.horizontal_adjustment), horizAdj) { v ->
                horizAdj = v
                binding.tvHorizontalAdjValue.text = "${v.toInt()}"
                updatePreview()
            }
        }

        binding.previewFrame.post { updatePreview() }
        setupDrag()
        binding.btnAddPageNumbers.setOnClickListener {
            processPageNumbers()
        }

    }

    // ---------------------------------------------------------------------------
    // Live preview
    // ---------------------------------------------------------------------------

    private fun updatePreview() {
        val frame = binding.previewFrame
        val tv    = binding.tvPreviewNumber
        val previewW = frame.width.toFloat()
        val previewH = frame.height.toFloat()
        if (previewW == 0f || previewH == 0f) { frame.post { updatePreview() }; return }

        val scaleX = previewW / A4_W
        val scaleY = previewH / A4_H
        val hAlign = alignment % 3   // 0=Left  1=Center  2=Right
        val vAlign = alignment / 3   // 0=Top   1=Bottom

        val text = if (textFormat == 1) "1 / 5" else "1"
        tv.text = text

        val previewFontPx = (fontSize * scaleX).coerceAtLeast(1f)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, previewFontPx)
        val tfStyle = when (fontStyle) {
            1    -> Typeface.BOLD
            2    -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val tf = Typeface.defaultFromStyle(tfStyle)
        tv.setTypeface(tf, tfStyle)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = previewFontPx
            typeface = tf
        }
        val textW = paint.measureText(text).coerceAtLeast(1f)
        val fm    = paint.fontMetrics   // ascent < 0, descent > 0

        // Horizontal: 50pt margin from edge (same as watermark)
        val viewX = dragPdfX?.let { it * scaleX } ?: when (hAlign) {
            0    -> 50f * scaleX + horizAdj * scaleX
            2    -> previewW - 50f * scaleX - textW + horizAdj * scaleX
            else -> (previewW - textW) / 2f + horizAdj * scaleX
        }

        // Vertical: 30pt margin for page numbers (top or bottom edge)
        val baseYinA4 = dragPdfY ?: when (vAlign) {
            0    -> A4_H - 30f + vertAdj   // Top
            else -> 30f + vertAdj           // Bottom
        }
        val viewBaselineY = (A4_H - baseYinA4) * scaleY
        val viewY = viewBaselineY + fm.ascent   // ascent < 0 → shifts above baseline

        val params = tv.layoutParams as android.widget.FrameLayout.LayoutParams
        params.gravity    = android.view.Gravity.NO_GRAVITY
        params.leftMargin = viewX.toInt()
        params.topMargin  = viewY.toInt()
        tv.layoutParams = params
    }

    // ---------------------------------------------------------------------------
    // Drag to reposition
    // ---------------------------------------------------------------------------

    private fun setupDrag() {
        val tv    = binding.tvPreviewNumber
        val frame = binding.previewFrame

        var startRawX = 0f
        var startRawY = 0f
        var startLeft = 0
        var startTop  = 0

        tv.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    startRawX = event.rawX
                    startRawY = event.rawY
                    val p = v.layoutParams as android.widget.FrameLayout.LayoutParams
                    startLeft = p.leftMargin
                    startTop  = p.topMargin
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val newLeft = startLeft + (event.rawX - startRawX).toInt()
                    val newTop  = startTop  + (event.rawY - startRawY).toInt()
                    val p = v.layoutParams as android.widget.FrameLayout.LayoutParams
                    p.gravity    = android.view.Gravity.NO_GRAVITY
                    p.leftMargin = newLeft
                    p.topMargin  = newTop
                    v.layoutParams = p

                    val scaleX        = frame.width.toFloat()  / A4_W
                    val scaleY        = frame.height.toFloat() / A4_H
                    val previewFontPx = (fontSize * scaleX).coerceAtLeast(1f)
                    val tfStyle = when (fontStyle) {
                        1 -> Typeface.BOLD; 2 -> Typeface.ITALIC; else -> Typeface.NORMAL
                    }
                    val ascent = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = previewFontPx
                        typeface = Typeface.defaultFromStyle(tfStyle)
                    }.fontMetrics.ascent
                    // topMargin = viewBaselineY + ascent  →  viewBaselineY = topMargin - ascent
                    val viewBaselineY = newTop - ascent
                    dragPdfX = newLeft / scaleX
                    dragPdfY = A4_H - viewBaselineY / scaleY
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    v.performClick()
                    true
                }
                else -> false
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Alignment dialog (6-position: top/bottom × left/center/right)
    // ---------------------------------------------------------------------------

    private fun showAlignmentDialog() {
        val dialogView = layoutInflater.inflate(R.layout.dialog_pn_alignment_picker, null)

        val radioIds = listOf(
            R.id.rb_pn_top_left,    R.id.rb_pn_top_center,    R.id.rb_pn_top_right,
            R.id.rb_pn_bottom_left, R.id.rb_pn_bottom_center, R.id.rb_pn_bottom_right
        )
        val itemIds = listOf(
            R.id.item_pn_top_left,    R.id.item_pn_top_center,    R.id.item_pn_top_right,
            R.id.item_pn_bottom_left, R.id.item_pn_bottom_center, R.id.item_pn_bottom_right
        )
        val radios = radioIds.map { dialogView.findViewById<RadioButton>(it) }
        var pending = alignment

        fun select(index: Int) {
            pending = index
            radios.forEachIndexed { i, rb -> rb.isChecked = (i == index) }
        }
        select(alignment)

        itemIds.forEachIndexed { index, id ->
            dialogView.findViewById<android.view.View>(id).setOnClickListener { select(index) }
        }

        val dialog = AlertDialog.Builder(this).setView(dialogView).create()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)

        dialogView.findViewById<android.view.View>(R.id.btn_close_pn_alignment).setOnClickListener {
            dialog.dismiss()
        }
        dialogView.findViewById<android.view.View>(R.id.btn_confirm_pn_alignment).setOnClickListener {
            alignment = pending
            dragPdfX  = null   // reset drag so preset takes effect
            dragPdfY  = null
            binding.tvAlignmentValue.text = alignmentLabels[alignment]
            updatePreview()
            dialog.dismiss()
        }
        dialog.show()
    }

    // ---------------------------------------------------------------------------
    // PDF processing
    // ---------------------------------------------------------------------------

    private fun processPageNumbers() {
        val file = selectedPdfFile ?: run {
            UiFeedback.show(this, R.string.toast_select_pdf_file, FeedbackKind.WARNING)
            pickPdf(); return
        }
        val progress = AppProgress.create(this, R.string.processing)
        progress.show()
        lifecycleScope.launch {
            try {
                val outName = "PageNum_${System.currentTimeMillis()}.pdf"
                val out = withContext(Dispatchers.IO) {
                    PdfToolsHelper.addPageNumbers(
                        this@AddPageNumberActivity, file, outName,
                        fontSize, fontType, fontStyle, alignment,
                        vertAdj, horizAdj, textFormat,
                        overrideX = dragPdfX,
                        overrideY = dragPdfY
                    )
                }
                progress.dismiss()
                showRenameAndFinish(out)
            } catch (e: Exception) {
                progress.dismiss()
                UiFeedback.show(this@AddPageNumberActivity, e.toUserMessage(this@AddPageNumberActivity), FeedbackKind.ERROR, long = true)
            }
        }
    }

    private fun showRenameAndFinish(file: File) {
        val view = layoutInflater.inflate(R.layout.dialog_rename_file, null)
        val et   = view.findViewById<android.widget.EditText>(R.id.et_file_name)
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

    private fun showAdjDialog(title: String, current: Float, onSet: (Float) -> Unit) {
        val values = arrayOf("-50", "-30", "-20", "-10", "0", "10", "20", "30", "50")
        AlertDialog.Builder(this).setTitle(title)
            .setItems(values) { _, w -> onSet(values[w].toFloat()) }.show()
    }

    private fun pickPdf() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/pdf"
        }, REQ_PICK_PDF)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_PDF && resultCode == RESULT_OK) {
            data?.data?.let { selectedPdfFile = uriToFile(it) }
        } else if (resultCode != RESULT_OK) finish()
    }

    private fun uriToFile(uri: Uri): File {
        val tmp = File(cacheDir, "pdf_page_num_input_${System.currentTimeMillis()}.pdf")
        contentResolver.openInputStream(uri)?.use { input -> FileOutputStream(tmp).use { input.copyTo(it) } }
        return tmp
    }

    companion object { private const val REQ_PICK_PDF = 101 }
}
