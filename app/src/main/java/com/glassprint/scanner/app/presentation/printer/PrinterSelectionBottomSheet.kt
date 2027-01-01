package com.glassprint.scanner.app.presentation.printer

import com.glassprint.scanner.app.util.ui.UiFeedback
import com.glassprint.scanner.app.util.ui.FeedbackKind
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.widget.doAfterTextChanged
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.BottomSheetPrinterSelectionBinding

class PrinterSelectionBottomSheet : BottomSheetDialogFragment() {

    companion object {
        const val TAG = "PrinterSelectionBottomSheet"
        private const val SCAN_TIMEOUT_MS = 15_000L
    }

    var onPrinterSelected: ((PrinterInfo) -> Unit)? = null

    /** Called when the sheet closes without a printer having been chosen. */
    var onCancelled: (() -> Unit)? = null
    private var printerChosen = false

    private var _binding: BottomSheetPrinterSelectionBinding? = null
    private val binding get() = _binding!!

    private lateinit var discoveryManager: PrinterDiscoveryManager
    private lateinit var adapter: PrinterAdapter

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetPrinterSelectionBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun getTheme(): Int = R.style.AppBottomSheetDialogTheme

    private val handler = Handler(Looper.getMainLooper())
    private val stopScanRunnable = Runnable { if (::discoveryManager.isInitialized) discoveryManager.stopDiscovery() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        discoveryManager = PrinterDiscoveryManager(requireContext())
        adapter = PrinterAdapter { printer ->
            PrinterRepository.save(requireContext(), printer)
            printerChosen = true
            onPrinterSelected?.invoke(printer)
            dismiss()
        }

        binding.rvPrinters.layoutManager = LinearLayoutManager(requireContext())
        binding.rvPrinters.adapter = adapter

        binding.btnRescan.setOnClickListener { startScan() }

        val addManual = {
            val ip = binding.etManualIp.text.toString().trim()
            if (ip.isValidIpAddress()) {
                binding.tvIpError.visibility = View.GONE
                val printer = PrinterInfo(name = "Printer ($ip)", host = ip, port = 631)
                PrinterRepository.save(requireContext(), printer)
                printerChosen = true
                onPrinterSelected?.invoke(printer)
                dismiss()
            } else {
                binding.tvIpError.visibility = View.VISIBLE
            }
        }
        binding.btnAddManual.setOnClickListener { addManual() }
        binding.etManualIp.doAfterTextChanged { binding.tvIpError.visibility = View.GONE }
        binding.etManualIp.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { addManual(); true } else false
        }

        discoveryManager.isScanning.observe(viewLifecycleOwner) { renderScanState() }
        discoveryManager.failed.observe(viewLifecycleOwner) { renderScanState() }
        discoveryManager.printers.observe(viewLifecycleOwner) { printers ->
            adapter.submitList(printers)
            renderScanState()
        }

        startScan()
    }

    private fun startScan() {
        handler.removeCallbacks(stopScanRunnable)
        discoveryManager.stopDiscovery()
        discoveryManager.startDiscovery()
        // Discovery never ends on its own; stop after a while so the help section can appear.
        handler.postDelayed(stopScanRunnable, SCAN_TIMEOUT_MS)
    }

    private fun renderScanState() {
        val b = _binding ?: return
        val scanning = discoveryManager.isScanning.value == true
        val failed = discoveryManager.failed.value == true
        val printers = discoveryManager.printers.value.orEmpty()

        b.progressDiscovery.visibility = if (scanning) View.VISIBLE else View.GONE
        b.skeletonPrinters.visibility = if (scanning && printers.isEmpty()) View.VISIBLE else View.GONE
        b.tvScanStatus.text = when {
            failed -> getString(R.string.printer_discovery_failed)
            scanning && printers.isEmpty() -> getString(R.string.scanning_for_printers)
            printers.isNotEmpty() -> resources.getQuantityString(R.plurals.plural_printers_found, printers.size, printers.size)
            else -> getString(R.string.printer_scan_none)
        }
        // Help is most useful once searching has finished without a result.
        b.cardHelp.visibility = if (!scanning && printers.isEmpty()) View.VISIBLE else View.GONE
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        if (!printerChosen) onCancelled?.invoke()
    }

    override fun onDestroyView() {
        handler.removeCallbacks(stopScanRunnable)
        discoveryManager.stopDiscovery()
        super.onDestroyView()
        _binding = null
    }
}

private fun String.isValidIpAddress(): Boolean {
    val parts = split(".")
    if (parts.size != 4) return false
    return parts.all { part ->
        val n = part.toIntOrNull() ?: return false
        n in 0..255
    }
}
