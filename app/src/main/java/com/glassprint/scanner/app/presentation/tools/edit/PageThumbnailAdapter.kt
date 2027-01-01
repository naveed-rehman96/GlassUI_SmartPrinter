package com.glassprint.scanner.app.presentation.tools.edit

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R

data class PageItem(val pageIndex: Int, var bitmap: Bitmap?, var markedForDeletion: Boolean = false)

class PageThumbnailAdapter(
    private val pages: MutableList<PageItem>,
    private val onToggle: (Int) -> Unit
) : RecyclerView.Adapter<PageThumbnailAdapter.VH>() {

    inner class VH(view: View) : RecyclerView.ViewHolder(view) {
        val img: ImageView = view.findViewById(R.id.img_page_thumb)
        val tvNum: TextView = view.findViewById(R.id.tv_page_number)
        val btnDelete: ImageView = view.findViewById(R.id.btn_delete_page)
        val overlay: View = view.findViewById(R.id.overlay_deleted)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_page_thumbnail, parent, false))

    override fun getItemCount() = pages.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = pages[position]
        holder.img.setImageBitmap(item.bitmap)
        holder.tvNum.text = "${item.pageIndex + 1}"
        holder.overlay.visibility = if (item.markedForDeletion) View.VISIBLE else View.GONE
        holder.btnDelete.setOnClickListener { onToggle(position) }
        holder.itemView.setOnClickListener { onToggle(position) }
    }

    fun toggleDeletion(position: Int) {
        pages[position].markedForDeletion = !pages[position].markedForDeletion
        notifyItemChanged(position)
    }

    fun resetAll() {
        pages.forEach { it.markedForDeletion = false }
        notifyDataSetChanged()
    }

    fun getMarkedIndices(): Set<Int> = pages.filter { it.markedForDeletion }.map { it.pageIndex }.toSet()

    fun updateBitmap(position: Int, bmp: Bitmap) {
        if (position < pages.size) {
            pages[position].bitmap = bmp
            notifyItemChanged(position)
        }
    }
}
