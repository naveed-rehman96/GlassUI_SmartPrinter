package com.glassprint.scanner.app.presentation.collage

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemPhotoGridBinding

/**
 * Collage-specific photo grid: adds a "swap" tap mode (first tap selects, second tap
 * swaps the two photos) on top of the usual remove button.
 */
class CollagePhotoAdapter(
    private val onRemove: (Int) -> Unit,
    private val onSwapTap: (Int) -> Unit
) : RecyclerView.Adapter<CollagePhotoAdapter.ViewHolder>() {

    private var items: List<Uri> = emptyList()
    var selectedForSwap: Int = -1
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    fun submitList(uris: List<Uri>) {
        items = uris
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemPhotoGridBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(items[position], position)
    }

    override fun getItemCount() = items.size

    inner class ViewHolder(private val binding: ItemPhotoGridBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(uri: Uri, position: Int) {
            Glide.with(binding.ivPhoto)
                .load(uri)
                .centerCrop()
                .placeholder(R.color.colorSurfaceVariant)
                .into(binding.ivPhoto)

            binding.ivPhoto.alpha = if (position == selectedForSwap) 0.5f else 1f
            binding.ivPhoto.setOnClickListener { onSwapTap(adapterPosition) }
            binding.btnRemove.setOnClickListener { onRemove(adapterPosition) }
        }
    }
}
