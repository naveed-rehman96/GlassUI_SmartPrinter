package com.glassprint.scanner.app.presentation.labels

import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.CenterCrop
import com.bumptech.glide.load.resource.bitmap.RoundedCorners
import com.glassprint.scanner.app.databinding.ItemLabelCellBinding

class LabelCellAdapter(
    private val count: Int,
    private val shape: String,
    private val cellHeightPx: Int,
    private val onCellClick: (Int) -> Unit
) : RecyclerView.Adapter<LabelCellAdapter.ViewHolder>() {

    private val images = arrayOfNulls<Uri>(count)

    fun setImage(index: Int, uri: Uri) {
        if (index in images.indices) {
            images[index] = uri
            notifyItemChanged(index)
        }
    }

    fun fillImages(uris: List<Uri>) {
        uris.take(count).forEachIndexed { i, uri -> images[i] = uri }
        notifyDataSetChanged()
    }

    fun fillAllWithSame(uri: Uri) {
        images.indices.forEach { images[it] = uri }
        notifyDataSetChanged()
    }

    fun getImages(): List<Uri?> = images.toList()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemLabelCellBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.root.layoutParams = binding.root.layoutParams.also { it.height = cellHeightPx }
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(images[position], position)
    }

    override fun getItemCount() = count

    inner class ViewHolder(private val binding: ItemLabelCellBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(uri: Uri?, position: Int) {
            if (uri != null) {
                binding.ivLabel.visibility = View.VISIBLE
                binding.layoutPlaceholder.visibility = View.GONE

                val request = Glide.with(binding.ivLabel).load(uri)
                when (shape) {
                    "circle" -> request.circleCrop().into(binding.ivLabel)
                    "ellipse" -> request.transform(CenterCrop(), RoundedCorners(300)).into(binding.ivLabel)
                    else -> request.centerCrop().into(binding.ivLabel)
                }
            } else {
                binding.ivLabel.visibility = View.GONE
                binding.layoutPlaceholder.visibility = View.VISIBLE
            }

            itemView.setOnClickListener { onCellClick(adapterPosition) }
        }
    }
}
