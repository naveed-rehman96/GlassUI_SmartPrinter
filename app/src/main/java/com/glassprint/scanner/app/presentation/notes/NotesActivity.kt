package com.glassprint.scanner.app.presentation.notes

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.TextWatcher
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import com.glassprint.scanner.app.BuildConfig
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityNotesBinding
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NotesActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNotesBinding

    // Pending format state (applied to newly typed chars when no selection)
    private var pendingBold = false
    private var pendingItalic = false
    private var pendingUnderline = false
    private var pendingSize = SIZE_MEDIUM
    private var pendingColor = COLOR_DEFAULT

    // TextWatcher tracking for insertion range
    private var insertStart = 0
    private var insertCount = 0
    private var isApplyingSpan = false

    // Swatch data (view → fill color)
    private lateinit var swatchEntries: List<Pair<View, Int>>

    companion object {
        const val SIZE_SMALL = 11
        const val SIZE_MEDIUM = 14
        const val SIZE_LARGE = 20
        val COLOR_DEFAULT = Color.parseColor("#1A1A1A")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNotesBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        setupFormatButtons()
        setupColorSwatches()
        setupTextWatcher()

        binding.btnConvert.setOnClickListener {
            val title = binding.etTitle.text?.toString()?.trim().orEmpty()
            val body = binding.etNote.editableText ?: SpannableStringBuilder()
            if (title.isEmpty() && body.isBlank()) {
                UiFeedback.show(this, R.string.toast_write_something_first, FeedbackKind.WARNING)
                return@setOnClickListener
            }
            convertToPdf(title, body)
        }
    }

    // ── Format buttons ────────────────────────────────────────────────────────

    private fun setupFormatButtons() {
        // Underline label: draw the "U" with an underline span
        val uLabel = SpannableString("U")
        uLabel.setSpan(UnderlineSpan(), 0, 1, 0)
        binding.btnUnderline.text = uLabel

        binding.btnBold.setOnClickListener {
            val (s, e) = selectionRange()
            if (s < e) toggleStyleSpanOnSelection(Typeface.BOLD)
            else { pendingBold = !pendingBold; binding.btnBold.isSelected = pendingBold }
        }

        binding.btnItalic.setOnClickListener {
            val (s, e) = selectionRange()
            if (s < e) toggleStyleSpanOnSelection(Typeface.ITALIC)
            else { pendingItalic = !pendingItalic; binding.btnItalic.isSelected = pendingItalic }
        }

        binding.btnUnderline.setOnClickListener {
            val (s, e) = selectionRange()
            if (s < e) {
                val ed = binding.etNote.editableText
                val spans = ed.getSpans(s, e, UnderlineSpan::class.java)
                if (spans.isNotEmpty()) spans.forEach { ed.removeSpan(it) }
                else ed.setSpan(UnderlineSpan(), s, e, Spannable.SPAN_EXCLUSIVE_INCLUSIVE)
            } else {
                pendingUnderline = !pendingUnderline
                binding.btnUnderline.isSelected = pendingUnderline
            }
        }

        binding.btnSizeS.setOnClickListener { applySize(SIZE_SMALL) }
        binding.btnSizeM.setOnClickListener { applySize(SIZE_MEDIUM) }
        binding.btnSizeL.setOnClickListener { applySize(SIZE_LARGE) }

        // Default: Medium selected
        binding.btnSizeM.isSelected = true
    }

    private fun applySize(size: Int) {
        pendingSize = size
        binding.btnSizeS.isSelected = size == SIZE_SMALL
        binding.btnSizeM.isSelected = size == SIZE_MEDIUM
        binding.btnSizeL.isSelected = size == SIZE_LARGE

        val (s, e) = selectionRange()
        if (s < e) {
            val ed = binding.etNote.editableText
            ed.getSpans(s, e, AbsoluteSizeSpan::class.java).forEach { ed.removeSpan(it) }
            if (size != SIZE_MEDIUM) {
                ed.setSpan(AbsoluteSizeSpan(size, true), s, e, Spannable.SPAN_EXCLUSIVE_INCLUSIVE)
            }
        }
    }

    private fun toggleStyleSpanOnSelection(style: Int) {
        val (s, e) = selectionRange()
        val ed = binding.etNote.editableText
        val existing = ed.getSpans(s, e, StyleSpan::class.java).filter { it.style == style }
        if (existing.isNotEmpty()) existing.forEach { ed.removeSpan(it) }
        else ed.setSpan(StyleSpan(style), s, e, Spannable.SPAN_EXCLUSIVE_INCLUSIVE)
    }

    // ── Color swatches ────────────────────────────────────────────────────────

    private fun setupColorSwatches() {
        swatchEntries = listOf(
            binding.swatchBlack to COLOR_DEFAULT,
            binding.swatchRed   to Color.parseColor("#E53935"),
            binding.swatchBlue  to Color.parseColor("#1976D2"),
            binding.swatchGreen to Color.parseColor("#388E3C"),
            binding.swatchPurple to Color.parseColor("#7B1FA2")
        )

        swatchEntries.forEach { (view, color) ->
            drawSwatch(view, color, selected = false)
            view.setOnClickListener {
                swatchEntries.forEach { (v, c) -> drawSwatch(v, c, selected = false) }
                drawSwatch(view, color, selected = true)
                pendingColor = color
                applyColorToSelection(color)
            }
        }

        // Black selected by default
        drawSwatch(binding.swatchBlack, COLOR_DEFAULT, selected = true)
    }

    private fun drawSwatch(view: View, fillColor: Int, selected: Boolean) {
        view.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fillColor)
            if (selected) setStroke(5, Color.parseColor("#1976D2"))
        }
    }

    private fun applyColorToSelection(color: Int) {
        val (s, e) = selectionRange()
        if (s < e) {
            val ed = binding.etNote.editableText
            ed.getSpans(s, e, ForegroundColorSpan::class.java).forEach { ed.removeSpan(it) }
            if (color != COLOR_DEFAULT) {
                ed.setSpan(ForegroundColorSpan(color), s, e, Spannable.SPAN_EXCLUSIVE_INCLUSIVE)
            }
        }
    }

    // ── TextWatcher — apply pending formats to newly typed chars ──────────────

    private fun setupTextWatcher() {
        binding.etNote.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                insertStart = start
                insertCount = count
            }

            override fun afterTextChanged(s: Editable?) {
                if (isApplyingSpan || s == null || insertCount <= 0) return
                val end = insertStart + insertCount
                if (end > s.length) return

                isApplyingSpan = true
                if (pendingBold)
                    s.setSpan(StyleSpan(Typeface.BOLD), insertStart, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (pendingItalic)
                    s.setSpan(StyleSpan(Typeface.ITALIC), insertStart, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (pendingUnderline)
                    s.setSpan(UnderlineSpan(), insertStart, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (pendingSize != SIZE_MEDIUM)
                    s.setSpan(AbsoluteSizeSpan(pendingSize, true), insertStart, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (pendingColor != COLOR_DEFAULT)
                    s.setSpan(ForegroundColorSpan(pendingColor), insertStart, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                isApplyingSpan = false
            }
        })
    }

    // ── PDF conversion ────────────────────────────────────────────────────────

    private fun convertToPdf(title: String, body: android.text.Spanned) {
        binding.btnConvert.isEnabled = false
        binding.btnConvert.text = getString(R.string.btn_generating)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val file = NotesPdfGenerator.generate(applicationContext, title, body)
                withContext(Dispatchers.Main) {
                    resetConvertButton()
                    startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@NotesActivity, file, title.ifBlank { "Note" }))
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    resetConvertButton()
                    UiFeedback.show(this@NotesActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun resetConvertButton() {
        binding.btnConvert.isEnabled = true
        binding.btnConvert.text = getString(R.string.btn_convert_pdf_preview)
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun selectionRange(): Pair<Int, Int> {
        val s = binding.etNote.selectionStart.coerceAtLeast(0)
        val e = binding.etNote.selectionEnd.coerceAtLeast(0)
        return s to e
    }
}
