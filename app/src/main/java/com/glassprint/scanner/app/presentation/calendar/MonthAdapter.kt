package com.glassprint.scanner.app.presentation.calendar

import com.glassprint.scanner.app.R
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.databinding.ItemMonthChipBinding

class MonthAdapter(
    private val months: List<String>,
    private var selectedIndex: Int,
    private val onMonthSelected: (index: Int) -> Unit
) : RecyclerView.Adapter<MonthAdapter.ViewHolder>() {

    inner class ViewHolder(val binding: ItemMonthChipBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemMonthChipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val selected = position == selectedIndex
        holder.binding.tvMonth.text = months[position]
        holder.binding.tvMonth.setBackgroundResource(
            if (selected) com.glassprint.scanner.app.R.drawable.glass_chip_selected
            else com.glassprint.scanner.app.R.drawable.glass_chip_unselected
        )
        holder.binding.tvMonth.setTextColor(
            if (selected) Color.WHITE else holder.binding.root.context.getColor(com.glassprint.scanner.app.R.color.colorTextPrimary)
        )
        holder.binding.tvMonth.setOnClickListener {
            val prev = selectedIndex
            selectedIndex = position
            notifyItemChanged(prev)
            notifyItemChanged(position)
            onMonthSelected(position)
        }
    }

    override fun getItemCount() = months.size
}
