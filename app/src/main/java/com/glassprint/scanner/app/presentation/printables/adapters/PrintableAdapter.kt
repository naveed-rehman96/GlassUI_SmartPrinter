package com.glassprint.scanner.app.presentation.printables.adapters

import android.util.Log
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.databinding.ItemPrintableBinding
import com.glassprint.scanner.app.presentation.printables.models.PrintableItem
import com.bumptech.glide.Glide

class PrintableAdapter(
    private val items: List<PrintableItem>,
    private val onItemClick: (item: PrintableItem) -> Unit,
) : RecyclerView.Adapter<PrintableAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemPrintableBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPrintableBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]

        Glide.with(holder.binding.ivPrintable.context)
            .load(item.url)
            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.ALL)
            .override(400, 400) // load smaller image to save memory and load faster
            .into(holder.binding.ivPrintable)

        Log.d("ivPrintable11", "onBindViewHolder: ${item.url}")
        holder.itemView.setOnClickListener { onItemClick(item) }
    }

    override fun getItemCount(): Int = items.size
}
