package com.glassprint.scanner.app.presentation.print

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.SheetPrintBinding
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.presentation.printer.PrinterHealth
import com.glassprint.scanner.app.presentation.printer.PrinterSelectionBottomSheet
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.ReviewPrompter
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import java.io.File

/**
 * The print flow in one sheet: Setup (printer, copies, color, pages, quality) -> Sending
 * (staged progress, cancellable) -> Success or a friendly Failure with next steps.
 */
class PrintSheet : BottomSheetDialogFragment() {

    private var _binding: SheetPrintBinding? = null
    private val binding get() = _binding!!
    private val vm: PrintSheetViewModel by viewModels()
    private var binding_updating = false

    override fun getTheme(): Int = R.style.AppBottomSheetDialogTheme

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = SheetPrintBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val path = requireArguments().getString(ARG_PATH)!!
        val jobName = requireArguments().getString(ARG_JOB_NAME)!!
        vm.init(File(path), jobName)

        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }

        binding.tvDocName.text = jobName
        setupControls()
        observe()
    }

    private fun setupControls() {
        binding.btnCopiesMinus.setOnClickListener { vm.update { it.copy(copies = (it.copies - 1).coerceAtLeast(1)) } }
        binding.btnCopiesPlus.setOnClickListener { vm.update { it.copy(copies = (it.copies + 1).coerceAtMost(MAX_COPIES)) } }

        binding.toggleColor.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !binding_updating) {
                vm.update { it.copy(colorMode = if (id == R.id.btn_bw) ColorMode.BLACK_WHITE else ColorMode.COLOR) }
            }
        }
        binding.togglePages.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !binding_updating) vm.update { it.copy(allPages = id == R.id.btn_pages_all) }
        }
        binding.toggleQuality.addOnButtonCheckedListener { _, id, checked ->
            if (checked && !binding_updating) {
                vm.update {
                    it.copy(
                        quality = when (id) {
                            R.id.btn_q_draft -> PrintQuality.DRAFT
                            R.id.btn_q_high -> PrintQuality.HIGH
                            else -> PrintQuality.STANDARD
                        }
                    )
                }
            }
        }
        binding.etFrom.doAfterTextChanged {
            if (!binding_updating) vm.update { s -> s.copy(fromPage = it?.toString()?.toIntOrNull() ?: 0) }
        }
        binding.etTo.doAfterTextChanged {
            if (!binding_updating) vm.update { s -> s.copy(toPage = it?.toString()?.toIntOrNull() ?: 0) }
        }

        binding.cardPrinter.setOnClickListener { choosePrinter() }
        binding.tvChangePrinter.setOnClickListener { choosePrinter() }

        binding.btnPrint.setOnClickListener {
            if (vm.printer.value == null) {
                choosePrinter()
            } else if (vm.selectedPages() == null) {
                UiFeedback.show(
                    requireContext(),
                    getString(R.string.print_range_invalid, vm.pageCount.value ?: 1),
                    FeedbackKind.WARNING
                )
            } else {
                vm.start()
            }
        }
        binding.btnSystemPrint.setOnClickListener {
            dismissAllowingStateLoss()
            PrintCoordinator.printWithSystem(requireActivity() as AppCompatActivity, vm.file, vm.jobName)
        }
        binding.btnCancelJob.setOnClickListener {
            vm.cancel()
            UiFeedback.show(requireContext(), R.string.print_cancelled, FeedbackKind.INFO)
        }
        binding.btnDone.setOnClickListener {
            val host = requireActivity()
            dismissAllowingStateLoss()
            ReviewPrompter.maybeAsk(host)
        }
        binding.btnHistory.setOnClickListener {
            dismissAllowingStateLoss()
            startActivity(Intent(requireContext(), PrintHistoryActivity::class.java))
        }
        binding.btnRetry.setOnClickListener { vm.backToSetup() }
        binding.btnErrorSystem.setOnClickListener {
            dismissAllowingStateLoss()
            PrintCoordinator.printWithSystem(requireActivity() as AppCompatActivity, vm.file, vm.jobName)
        }
        binding.btnErrorOtherPrinter.setOnClickListener {
            vm.backToSetup()
            choosePrinter()
        }
    }

    private fun choosePrinter() {
        val sheet = PrinterSelectionBottomSheet()
        sheet.onPrinterSelected = { printer -> vm.setPrinter(printer) }
        sheet.show(parentFragmentManager, PrinterSelectionBottomSheet.TAG)
    }

    private fun observe() {
        vm.settings.observe(viewLifecycleOwner) { renderSettings(it) }
        vm.pageCount.observe(viewLifecycleOwner) { renderDocMeta(); renderSummary() }
        vm.thumbnail.observe(viewLifecycleOwner) { bmp -> bmp?.let { binding.ivThumb.setImageBitmap(it) } }
        vm.printer.observe(viewLifecycleOwner) { renderPrinter(); renderSummary() }
        vm.health.observe(viewLifecycleOwner) { renderPrinter() }
        vm.phase.observe(viewLifecycleOwner) { renderPhase(it) }
    }

    private fun renderDocMeta() {
        val pages = vm.pageCount.value ?: 0
        binding.tvDocMeta.text = if (pages > 0) {
            getString(R.string.print_document_meta, resources.getQuantityString(R.plurals.plural_pages, pages, pages))
        } else ""
    }

    private fun renderSettings(s: PrintSettings) {
        binding_updating = true
        binding.tvCopies.text = s.copies.toString()
        binding.toggleColor.check(if (s.colorMode == ColorMode.BLACK_WHITE) R.id.btn_bw else R.id.btn_color)
        binding.togglePages.check(if (s.allPages) R.id.btn_pages_all else R.id.btn_pages_range)
        binding.rowRange.visibility = if (s.allPages) View.GONE else View.VISIBLE
        binding.toggleQuality.check(
            when (s.quality) {
                PrintQuality.DRAFT -> R.id.btn_q_draft
                PrintQuality.HIGH -> R.id.btn_q_high
                PrintQuality.STANDARD -> R.id.btn_q_standard
            }
        )
        if (!s.allPages) {
            val from = if (s.fromPage > 0) s.fromPage.toString() else ""
            val to = if (s.toPage > 0) s.toPage.toString() else ""
            if (binding.etFrom.text.toString() != from) binding.etFrom.setText(from)
            if (binding.etTo.text.toString() != to) binding.etTo.setText(to)
        }
        binding_updating = false
        renderSummary()
    }

    private fun renderSummary() {
        val s = vm.settings.value ?: return
        val pages = vm.selectedPages()?.size ?: 0
        val pagesText = resources.getQuantityString(R.plurals.plural_pages, pages, pages)
        val copiesText = resources.getQuantityString(R.plurals.plural_copies, s.copies, s.copies)
        val colorText = getString(if (s.colorMode == ColorMode.COLOR) R.string.print_color else R.string.print_bw)
        binding.tvSummary.text = getString(R.string.print_summary, pagesText, copiesText, colorText)
    }

    private fun renderPrinter() {
        val printer = vm.printer.value
        val statusView = binding.tvPrinterStatus
        if (printer == null) {
            binding.tvPrinterName.setText(R.string.print_no_printer)
            statusView.visibility = View.GONE
            binding.tvChangePrinter.setText(R.string.print_choose_printer)
            binding.btnPrint.setText(R.string.print_choose_printer)
            return
        }
        binding.tvPrinterName.text = printer.name
        binding.tvChangePrinter.setText(R.string.print_change)
        binding.btnPrint.setText(R.string.print_button)
        statusView.visibility = View.VISIBLE
        val (label, fg, bg) = when (vm.health.value ?: PrinterHealth.CHECKING) {
            PrinterHealth.READY -> Triple(R.string.print_status_ready, R.color.colorSuccess, R.color.colorSuccessContainer)
            PrinterHealth.OFFLINE -> Triple(R.string.print_chip_offline, R.color.colorError, R.color.colorErrorContainer)
            PrinterHealth.NOT_READY -> Triple(R.string.print_status_not_ready, R.color.colorWarning, R.color.colorWarningContainer)
            PrinterHealth.CHECKING -> Triple(R.string.print_chip_checking, R.color.colorTextSecondary, R.color.colorSurfaceVariant)
        }
        statusView.setText(label)
        statusView.setTextColor(ContextCompat.getColor(requireContext(), fg))
        statusView.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), bg))
        // Status is conveyed by text plus a dot, never by color alone.
        val dot = ContextCompat.getDrawable(requireContext(), R.drawable.bg_status_dot)!!.mutate()
        dot.setTint(ContextCompat.getColor(requireContext(), fg))
        statusView.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
    }

    private fun renderPhase(phase: PrintSheetViewModel.Phase) {
        binding.groupSetup.visibility = if (phase is PrintSheetViewModel.Phase.Setup) View.VISIBLE else View.GONE
        binding.groupProgress.visibility =
            if (phase is PrintSheetViewModel.Phase.Connecting || phase is PrintSheetViewModel.Phase.Sending) View.VISIBLE else View.GONE
        binding.groupSuccess.visibility = if (phase is PrintSheetViewModel.Phase.Success) View.VISIBLE else View.GONE
        binding.groupError.visibility = if (phase is PrintSheetViewModel.Phase.Failure) View.VISIBLE else View.GONE
        isCancelable = phase !is PrintSheetViewModel.Phase.Connecting && phase !is PrintSheetViewModel.Phase.Sending

        when (phase) {
            is PrintSheetViewModel.Phase.Connecting -> {
                binding.tvStage.setText(R.string.print_stage_connecting)
                binding.bar.isIndeterminate = true
            }
            is PrintSheetViewModel.Phase.Sending -> {
                binding.tvStage.text = getString(R.string.print_stage_sending, phase.current, phase.total)
                if (binding.bar.isIndeterminate) {
                    binding.bar.visibility = View.INVISIBLE
                    binding.bar.isIndeterminate = false
                    binding.bar.visibility = View.VISIBLE
                }
                binding.bar.max = phase.total
                binding.bar.setProgressCompat(phase.current, true)
            }
            is PrintSheetViewModel.Phase.Success -> {
                binding.tvSuccessTitle.text = getString(R.string.print_success_title, phase.printerName)
                val pages = resources.getQuantityString(R.plurals.plural_pages, phase.pages, phase.pages)
                val copies = resources.getQuantityString(R.plurals.plural_copies, phase.copies, phase.copies)
                binding.tvSuccessMeta.text = getString(R.string.print_history_meta, pages, copies)
                binding.root.performHapticFeedback(
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) android.view.HapticFeedbackConstants.CONFIRM
                    else android.view.HapticFeedbackConstants.CONTEXT_CLICK
                )
                binding.flSuccessIcon.scaleX = 0.4f
                binding.flSuccessIcon.scaleY = 0.4f
                binding.flSuccessIcon.animate().scaleX(1f).scaleY(1f).setDuration(380)
                    .setInterpolator(OvershootInterpolator(2f)).start()
            }
            is PrintSheetViewModel.Phase.Failure -> {
                binding.tvErrorMessage.text = when (phase.kind) {
                    PrintSheetViewModel.Kind.UNREACHABLE -> getString(R.string.print_error_unreachable, phase.printerName)
                    PrintSheetViewModel.Kind.NOT_READY -> getString(R.string.print_error_not_ready, phase.printerName)
                    PrintSheetViewModel.Kind.FAILED -> getString(R.string.err_print_failed)
                }
            }
            PrintSheetViewModel.Phase.Setup -> Unit
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "PrintSheet"
        private const val ARG_PATH = "path"
        private const val ARG_JOB_NAME = "jobName"
        private const val MAX_COPIES = 99

        fun show(activity: AppCompatActivity, file: File, jobName: String) {
            val fm = activity.supportFragmentManager
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            PrintSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_PATH, file.absolutePath)
                    putString(ARG_JOB_NAME, jobName)
                }
            }.show(fm, TAG)
        }
    }
}
