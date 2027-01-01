package com.glassprint.scanner.app.presentation.photos

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemPhotoGridBinding

class PhotoGridAdapter(
    private val onRemove: (Int) -> Unit
) : RecyclerView.Adapter<PhotoGridAdapter.ViewHolder>() {

    private var items: List<Uri> = emptyList()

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

            binding.btnRemove.setOnClickListener { onRemove(adapterPosition) }
        }
    }
}
