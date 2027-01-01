package com.glassprint.scanner.app.presentation.home

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.LayoutRes
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.presentation.printer.PrintJobRunner
import com.glassprint.scanner.app.presentation.printer.PrinterHealth
import com.glassprint.scanner.app.presentation.printer.PrinterInfo
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.FragmentHomeBinding
import com.glassprint.scanner.app.presentation.aidoc.AiDocumentActivity
import com.glassprint.scanner.app.presentation.aidoc.AiDocumentType
import com.glassprint.scanner.app.presentation.calendar.CalendarActivity
import com.glassprint.scanner.app.presentation.clipboard.ClipboardActivity
import com.glassprint.scanner.app.presentation.collage.CollageActivity
import com.glassprint.scanner.app.presentation.crop.PhotoCropActivity
import com.glassprint.scanner.app.presentation.contacts.ContactsActivity
import com.glassprint.scanner.app.presentation.formats.FormatLayoutActivity
import com.glassprint.scanner.app.presentation.labels.LabelShapesActivity
import com.glassprint.scanner.app.presentation.notes.NotesActivity
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.printables.PrintablesActivity
import com.glassprint.scanner.app.presentation.printer.PrinterRepository
import com.glassprint.scanner.app.presentation.printer.PrinterSelectionBottomSheet
import com.glassprint.scanner.app.presentation.quizzes.ui.activities.QuizzesActivity
import com.glassprint.scanner.app.presentation.scanner.activities.DocumentScannerActivity
import com.glassprint.scanner.app.presentation.webpage.WebpageActivity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private lateinit var recentAdapter: HomeRecentAdapter

    private companion object {
        const val RECENT_LIMIT = 6
    }

    private val pickPdf = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { openPdfFromUri(it) }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setClickListeners()
    }

    private fun setClickListeners(){
        binding.btnConnect.setOnClickListener { connectPrinter() }

        binding.scanDocBtn.setOnClickListener {

            startActivity(
                Intent(
                    requireContext(),
                    DocumentScannerActivity::class.java
                )
            )

        }

        // The whole banner is one big target for the same action
        binding.btnScanDocument.setOnClickListener { binding.scanDocBtn.performClick() }

        setupTiles()
        setupRecents()
    }

    private fun setupTiles() {
        val ctx = requireContext()
        fun open(cls: Class<*>) = startActivity(Intent(ctx, cls))
        fun ai(type: AiDocumentType) = startActivity(AiDocumentActivity.createIntent(ctx, type))

        val quickPrint = listOf(
            HomeTile(R.drawable.ic_home_photos, R.string.photos) {
                AddImageBottomSheet().show(childFragmentManager, AddImageBottomSheet.TAG)
            },
            HomeTile(R.drawable.ic_home_documents, R.string.documents) {
                pickPdf.launch("application/pdf")
            },
            HomeTile(R.drawable.ic_home_webpage, R.string.webpage) { open(WebpageActivity::class.java) },
            HomeTile(R.drawable.ic_home_collage, R.string.collage) { open(CollageActivity::class.java) },
            HomeTile(R.drawable.ic_home_crop, R.string.photo_crop) { open(PhotoCropActivity::class.java) },
            HomeTile(R.drawable.ic_home_text_ocr, R.string.text_ocr) { open(com.glassprint.scanner.app.presentation.ocr.TextOcrActivity::class.java) }
        )
        val aiDocs = listOf(
            HomeTile(R.drawable.ic_ai_cover_letter, R.string.cover_letter) { ai(AiDocumentType.COVER_LETTER) },
            HomeTile(R.drawable.ic_ai_application, R.string.application_letter) { ai(AiDocumentType.APPLICATION) },
            HomeTile(R.drawable.ic_ai_resume, R.string.resume_cv) { ai(AiDocumentType.RESUME) },
            HomeTile(R.drawable.ic_ai_business_letter, R.string.business_letter) { ai(AiDocumentType.BUSINESS_LETTER) }
        )
        val productivity = listOf(
            HomeTile(R.drawable.ic_home_notes, R.string.notes) { open(NotesActivity::class.java) },
            HomeTile(R.drawable.ic_home_calendar, R.string.calendar) { open(CalendarActivity::class.java) },
            HomeTile(R.drawable.ic_home_quizzes, R.string.quizzes) { open(QuizzesActivity::class.java) },
            HomeTile(R.drawable.ic_home_clipboard, R.string.clipboard) { open(ClipboardActivity::class.java) },
            HomeTile(R.drawable.ic_home_contacts, R.string.contacts) { open(ContactsActivity::class.java) },
            HomeTile(R.drawable.ic_home_printables, R.string.printables) { open(PrintablesActivity::class.java) }
        )
        // Text OCR now lives inside the Scanner flow itself, so its standalone Home shortcut was removed.
        val tools = listOf(
            HomeTile(R.drawable.ic_home_labels, R.string.labels) { open(LabelShapesActivity::class.java) },
            HomeTile(R.drawable.ic_home_formats, R.string.formats) { open(FormatLayoutActivity::class.java) }
        )

        fun RecyclerView.bindGrid(tiles: List<HomeTile>, columns: Int, @LayoutRes layout: Int) {
            layoutManager = GridLayoutManager(ctx, columns)
            adapter = HomeTileAdapter(tiles, layout)
        }
        // Large text needs wider tiles, or labels break in the middle of a word
        val shortcutColumns = if (resources.configuration.fontScale > 1.3f) 2 else 3
        binding.rvQuickPrint.bindGrid(quickPrint, shortcutColumns, R.layout.item_home_shortcut)
        binding.rvAi.layoutManager = LinearLayoutManager(ctx, LinearLayoutManager.HORIZONTAL, false)
        binding.rvAi.adapter = HomeTileAdapter(aiDocs, R.layout.item_home_feature)
        binding.rvProductivity.bindGrid(productivity, 2, R.layout.item_home_row)
        binding.rvTools.bindGrid(tools, 2, R.layout.item_home_row)
    }

    private fun setupRecents() {
        recentAdapter = HomeRecentAdapter { file ->
            startActivity(PdfPreviewActivity.createIntent(requireContext(), file, file.nameWithoutExtension, goHome = false))
        }
        binding.rvRecent.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        binding.rvRecent.adapter = recentAdapter
    }

    /** Newest PDFs from the Scanned tab's two folders; the section hides itself when empty. */
    private fun refreshRecents() {
        val filesDir = requireContext().filesDir
        viewLifecycleOwner.lifecycleScope.launch {
            val recent = withContext(Dispatchers.IO) {
                listOf("scanned_pdfs", "pdf_tools_output")
                    .flatMap { dir ->
                        File(filesDir, dir)
                            .listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
                            ?.toList() ?: emptyList()
                    }
                    .sortedByDescending { it.lastModified() }
                    .take(RECENT_LIMIT)
            }
            _binding?.let {
                recentAdapter.submitList(recent)
                it.sectionRecent.visibility = if (recent.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPrinterStatus()
        refreshRecents()
    }
    private fun connectPrinter() {
        val sheet = PrinterSelectionBottomSheet()
        sheet.onPrinterSelected = { printer ->
            binding.tvPrinterName.text = printer.name
            binding.tvPrinterDesc.text = "${printer.host}:${printer.port}"
            binding.btnConnect.setText(R.string.btn_change_printer)
        }
        sheet.show(childFragmentManager, PrinterSelectionBottomSheet.TAG)
    }

    private fun refreshPrinterStatus() {
        val printer = PrinterRepository.load(requireContext())
        if (printer == null) {
            binding.tvPrinterName.setText(R.string.no_printer_added)
            binding.tvPrinterDesc.setText(R.string.no_printer_desc)
            binding.btnConnect.setText(R.string.tap_to_connect)
            binding.cardPrinter.setOnClickListener(null)
            binding.cardPrinter.isClickable = false
            return
        }
        binding.tvPrinterName.text = printer.name
        binding.btnConnect.setText(R.string.btn_change_printer)
        showPrinterHealth(printer, PrinterHealth.CHECKING)
        // Tapping the card re-checks the printer.
        binding.cardPrinter.setOnClickListener { refreshPrinterStatus() }
        viewLifecycleOwner.lifecycleScope.launch {
            val health = PrintJobRunner.checkHealth(printer)
            if (_binding != null) showPrinterHealth(printer, health)
        }
    }

    /** Shows "● Ready" (or Offline / Not ready) above the address so status never relies on color alone. */
    private fun showPrinterHealth(printer: PrinterInfo, health: PrinterHealth) {
        val ctx = requireContext()
        val (label, color) = when (health) {
            PrinterHealth.READY -> R.string.print_status_ready to R.color.colorSuccess
            PrinterHealth.OFFLINE -> R.string.print_chip_offline to R.color.colorError
            PrinterHealth.NOT_READY -> R.string.print_status_not_ready to R.color.colorWarning
            PrinterHealth.CHECKING -> R.string.print_chip_checking to R.color.colorTextSecondary
        }
        val status = "● " + getString(label)
        val text = SpannableStringBuilder(status).apply {
            setSpan(ForegroundColorSpan(ContextCompat.getColor(ctx, color)), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(StyleSpan(Typeface.BOLD), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            append("\n${printer.host}:${printer.port}")
        }
        binding.tvPrinterDesc.text = text
    }

    private fun openPdfFromUri(uri: Uri) {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val cursor = context.contentResolver.query(
                        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                    )
                    val name = cursor?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }?.takeIf { it.endsWith(".pdf", ignoreCase = true) } ?: "document.pdf"

                    val dir = File(context.filesDir, "scanned_pdfs").also { it.mkdirs() }
                    val incomingSize = context.contentResolver.openAssetFileDescriptor(uri, "r")
                        ?.use { it.length } ?: -1L
                    var dest = File(dir, name)
                    var n = 1
                    // Same name and size means the user re-opened a file already saved: reuse it.
                    while (dest.exists() && !(incomingSize >= 0 && dest.length() == incomingSize)) {
                        dest = File(dir, "${name.removeSuffix(".pdf")} ($n).pdf")
                        n++
                    }
                    if (dest.exists()) return@runCatching dest
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output) }
                    }
                    dest
                }.getOrNull()
            }
            if (file != null) {
                startActivity(PdfPreviewActivity.createIntent(context, file, file.nameWithoutExtension, goHome = false))
            } else {
                UiFeedback.show(requireContext(), getString(R.string.toast_pdf_read_failed), FeedbackKind.ERROR)
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

}
