package com.glassprint.scanner.app.presentation.tools

import com.glassprint.scanner.app.util.ui.AppDialog
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.databinding.FragmentToolsBinding
import com.glassprint.scanner.app.presentation.tools.convert.DocumentConverterActivity
import com.glassprint.scanner.app.presentation.tools.convert.ImageToPdfActivity
import com.glassprint.scanner.app.presentation.tools.convert.QrToPdfActivity
import com.glassprint.scanner.app.presentation.webpage.WebpageActivity
import com.glassprint.scanner.app.presentation.tools.edit.AddPageNumberActivity
import com.glassprint.scanner.app.presentation.tools.edit.AddWatermarkActivity
import com.glassprint.scanner.app.presentation.tools.edit.DeletePagesActivity
import com.glassprint.scanner.app.presentation.tools.edit.MergePdfActivity
import com.glassprint.scanner.app.presentation.tools.edit.ReorderPagesActivity
import com.glassprint.scanner.app.presentation.tools.security.PasswordProtectActivity
import com.glassprint.scanner.app.presentation.tools.sign.SignPdfActivity

class ToolsFragment : Fragment() {

    private var _binding: FragmentToolsBinding? = null
    private val binding get() = _binding!!
    private var category = 0

    private companion object {
        const val STATE_CATEGORY = "tools_category"
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentToolsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setupToolCards()
        setupCategories(savedInstanceState?.getInt(STATE_CATEGORY) ?: 0)
    }

    /** Chips switch between all groups (first chip) and a single one. */
    private fun setupCategories(initial: Int) {
        val chips = with(binding) { listOf(chipAll, chipToPdf, chipFromPdf, chipCreate, chipEdit, chipOrganize) }
        val sections = with(binding) { listOf(sectionToPdf, sectionFromPdf, sectionCreate, sectionEdit, sectionOrganize) }
        fun select(index: Int) {
            category = index
            chips.forEachIndexed { i, chip -> chip.isSelected = i == index }
            sections.forEachIndexed { i, section ->
                section.visibility = if (index == 0 || i == index - 1) View.VISIBLE else View.GONE
            }
        }
        chips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                select(i)
                binding.scrollConvert.scrollTo(0, 0)
            }
        }
        select(initial)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_CATEGORY, category)
    }

    private fun setupToolCards() {
        binding.cardImagePdf.setOnClickListener {
            launch(ImageToPdfActivity::class.java)
        }
        binding.cardMergePdf.setOnClickListener {
            launch(MergePdfActivity::class.java)
        }
        binding.cardDeletePages.setOnClickListener {
            launch(DeletePagesActivity::class.java)

        }
        binding.cardWatermark.setOnClickListener {
            launch(AddWatermarkActivity::class.java)
        }
        binding.cardPageNumber.setOnClickListener {
            launch(AddPageNumberActivity::class.java)
        }
        binding.cardSignPdf.setOnClickListener {
            launch(SignPdfActivity::class.java)
        }
        binding.cardQrPdf.setOnClickListener {
            launch(QrToPdfActivity::class.java)
        }

        binding.cardReorderPages.setOnClickListener {
            launch(ReorderPagesActivity::class.java)
        }
        binding.cardCreatePdf.setOnClickListener {
            launch(PasswordProtectActivity::class.java)
        }

        binding.cardWordPdf.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.WORD_TO_PDF)
        }
        binding.cardPptPdf.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.PPT_TO_PDF)
        }
        binding.cardExcelPdf.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.EXCEL_TO_PDF)
        }
        binding.cardBrowserPdf.setOnClickListener {
            launch(WebpageActivity::class.java)
        }
        binding.cardPdfWord.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.PDF_TO_WORD)
        }
        binding.cardPdfPpt.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.PDF_TO_PPT)
        }
        binding.cardPdfExcel.setOnClickListener {
            launchConverter(DocumentConverterActivity.ConversionMode.PDF_TO_EXCEL)
        }

    }

    private fun launch(cls: Class<*>) {
        startActivity(Intent(requireContext(), cls))
    }

    private fun launchConverter(mode: DocumentConverterActivity.ConversionMode) {
        startActivity(DocumentConverterActivity.createIntent(requireContext(), mode))
    }

    private fun showComingSoon() {
        UiFeedback.show(requireContext(), R.string.toast_coming_soon, FeedbackKind.INFO)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
