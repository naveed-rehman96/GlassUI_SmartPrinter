package com.glassprint.scanner.app.presentation.printer

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.databinding.ItemPrinterBinding

class PrinterAdapter(
    private val onClick: (PrinterInfo) -> Unit
) : RecyclerView.Adapter<PrinterAdapter.ViewHolder>() {

    private var items: List<PrinterInfo> = emptyList()

    fun submitList(list: List<PrinterInfo>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPrinterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemPrinterBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(printer: PrinterInfo) {
            binding.tvPrinterName.text = printer.name
            binding.tvPrinterHost.text = "${printer.host}:${printer.port}"
            binding.root.setOnClickListener { onClick(printer) }
        }
    }
}
