package com.glassprint.scanner.app.presentation.printables.adapters

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.databinding.ItemCategoryBinding
import com.glassprint.scanner.app.presentation.printables.PrintablesActivity
import com.glassprint.scanner.app.presentation.printables.models.PrintableCategory
import com.glassprint.scanner.app.presentation.printables.models.PrintableItem

class CategoryAdapter(
    private val categories: List<PrintableCategory>,
    private val onSeeAllClick: (PrintableCategory) -> Unit,
    private val onItemClick: (item: PrintableItem) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.ViewHolder>() {

    class ViewHolder(val binding: ItemCategoryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCategoryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val category = categories[position]
        holder.binding.tvCategoryName.text = category.name
        
        if (holder.binding.rvItems.layoutManager == null) {
            holder.binding.rvItems.layoutManager = LinearLayoutManager(holder.itemView.context, LinearLayoutManager.HORIZONTAL, false)
        }
        if (holder.binding.rvItems.adapter == null) {
            holder.binding.rvItems.adapter = PrintableAdapter(category.items) { item -> onItemClick(item) }
        }

        holder.binding.tvSeeAll.setOnClickListener { onSeeAllClick(category) }
    }

    override fun getItemCount(): Int = categories.size
}
