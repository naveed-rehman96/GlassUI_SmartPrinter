package com.glassprint.scanner.app.presentation.scanner.adapters

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.databinding.ItemScannedPageBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScannedPagesAdapter(
    private val scope: CoroutineScope,
    private val onDelete: (index: Int) -> Unit,
    private val onPageClick: (index: Int, path: String) -> Unit
) : RecyclerView.Adapter<ScannedPagesAdapter.VH>() {

    private val pages = mutableListOf<String>()

    fun submitList(newPages: List<String>) {
        pages.clear()
        pages.addAll(newPages)
        notifyDataSetChanged()
    }

    inner class VH(val binding: ItemScannedPageBinding) :
        RecyclerView.ViewHolder(binding.root) {
        var loadJob: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemScannedPageBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.loadJob?.cancel()
        val path = pages[position]

        holder.binding.tvPageNum.text = "${position + 1}"
        holder.binding.ivPage.setImageBitmap(null)

        holder.binding.btnDelete.setOnClickListener { onDelete(holder.bindingAdapterPosition) }
        holder.itemView.setOnClickListener { onPageClick(holder.bindingAdapterPosition, path) }

        holder.loadJob = scope.launch(Dispatchers.IO) {
            val bmp = loadThumbnail(path, 400, 560)
            withContext(Dispatchers.Main) {
                if (holder.bindingAdapterPosition == position) {
                    holder.binding.ivPage.setImageBitmap(bmp)
                }
            }
        }
    }

    override fun onViewRecycled(holder: VH) {
        holder.loadJob?.cancel()
        holder.binding.ivPage.setImageBitmap(null)
        super.onViewRecycled(holder)
    }

    override fun getItemCount() = pages.size

    private fun loadThumbnail(path: String, reqW: Int, reqH: Int) =
        BitmapFactory.Options().let { opts ->
            opts.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, opts)
            opts.inSampleSize = calculateInSampleSize(opts, reqW, reqH)
            opts.inJustDecodeBounds = false
            BitmapFactory.decodeFile(path, opts)
        }

    private fun calculateInSampleSize(
        opts: BitmapFactory.Options, reqW: Int, reqH: Int
    ): Int {
        val h = opts.outHeight; val w = opts.outWidth
        var n = 1
        if (h > reqH || w > reqW) {
            val hh = h / 2; val hw = w / 2
            while (hh / n >= reqH && hw / n >= reqW) n *= 2
        }
        return n
    }
}
