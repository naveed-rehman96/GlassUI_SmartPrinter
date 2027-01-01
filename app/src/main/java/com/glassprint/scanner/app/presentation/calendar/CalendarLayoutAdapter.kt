package com.glassprint.scanner.app.presentation.calendar

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemCalendarLayoutBinding

class CalendarLayoutAdapter(
    private val designs: List<CalendarDesign>,
    private val month: Int,
    private val year: Int,
    private var selectedIndex: Int = 0,
    private val onLayoutSelected: (design: CalendarDesign) -> Unit
) : RecyclerView.Adapter<CalendarLayoutAdapter.ViewHolder>() {

    inner class ViewHolder(val binding: ItemCalendarLayoutBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemCalendarLayoutBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val design = designs[position]
        val selected = position == selectedIndex

        val thumb = CalendarRenderer.thumbnail(design, month, year)
        holder.binding.ivThumbnail.setImageBitmap(thumb)

        holder.binding.viewBorder.setBackgroundResource(
            if (selected) R.drawable.bg_calendar_thumb_selected
            else R.drawable.bg_calendar_thumb_normal
        )
        holder.binding.ivCheck.visibility = if (selected) android.view.View.VISIBLE else android.view.View.GONE

        holder.binding.root.setOnClickListener {
            val prev = selectedIndex
            selectedIndex = position
            notifyItemChanged(prev)
            notifyItemChanged(position)
            onLayoutSelected(design)
        }
    }

    override fun getItemCount() = designs.size
}
