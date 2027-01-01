package com.glassprint.scanner.app.presentation.scanned

import android.graphics.Bitmap
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemScannedPdfBinding
import com.glassprint.scanner.app.presentation.printer.PrintJobRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small in-memory cache so thumbnails survive scrolling and re-sorting. */
private object ThumbnailCache {
    private val bitmaps = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 16).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }
    private val pages = HashMap<String, Int>()

    fun key(file: File) = "${file.absolutePath}:${file.lastModified()}"
    fun bitmap(key: String): Bitmap? = bitmaps.get(key)
    fun pages(key: String): Int? = pages[key]
    fun put(key: String, bitmap: Bitmap?, pageCount: Int) {
        if (bitmap != null) bitmaps.put(key, bitmap)
        pages[key] = pageCount
    }
}

class ScannedPdfAdapter(
    private val scope: CoroutineScope,
    private val onOpen: (DocItem) -> Unit,
    private val onMore: (DocItem, View) -> Unit,
    private val onToggleSelect: (File) -> Unit,
    private val onStartSelect: (File) -> Unit
) : ListAdapter<DocItem, ScannedPdfAdapter.ViewHolder>(DIFF) {

    private var selectionMode = false
    private var selected: Set<String> = emptySet()

    fun setSelection(mode: Boolean, paths: Set<String>) {
        selectionMode = mode
        selected = paths
        notifyItemRangeChanged(0, itemCount, PAYLOAD_SELECTION)
    }

    inner class ViewHolder(private val binding: ItemScannedPdfBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var pageCount = 0

        fun bind(item: DocItem) {
            val ctx = binding.root.context
            val isPdf = item.extension == "pdf"
            binding.tvPdfName.text = item.title
            val date = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(item.modified))
            val sizeKb = item.size / 1024
            val sizeStr = if (sizeKb >= 1024) "${"%.1f".format(sizeKb / 1024f)} MB" else "$sizeKb KB"
            binding.tvPdfInfo.text = ctx.getString(R.string.file_info_format, date, sizeStr)
            bindSelection(item)
            bindThumbnail(item, isPdf)

            binding.card.setOnClickListener {
                if (!selectionMode) onOpen(item) else onToggleSelect(item.file)
            }
            binding.card.setOnLongClickListener {
                if (selectionMode) onToggleSelect(item.file) else onStartSelect(item.file)
                true
            }
            binding.btnMore.setOnClickListener { onMore(item, binding.btnMore) }
        }

        fun bindSelection(item: DocItem) {
            val isSelected = item.file.absolutePath in selected
            binding.ivCheck.visibility = if (isSelected) View.VISIBLE else View.GONE
            binding.card.setBackgroundResource(
                if (isSelected) R.drawable.glass_selected_background else R.drawable.glass_card_background
            )
            binding.btnMore.visibility = if (selectionMode) View.INVISIBLE else View.VISIBLE
        }

        private fun bindPageCount() {
            binding.tvPdfPages.text = if (pageCount > 0) {
                binding.root.resources.getQuantityString(R.plurals.plural_pages, pageCount, pageCount)
            } else ""
            binding.tvPdfPages.visibility = if (pageCount > 0) View.VISIBLE else View.GONE
        }

        private fun bindThumbnail(item: DocItem, isPdf: Boolean) {
            val file = item.file
            val key = ThumbnailCache.key(file)
            binding.ivThumb.tag = key
            pageCount = 0
            if (!isPdf) {
                binding.ivThumb.setImageResource(R.drawable.ic_set_doc)
                binding.ivThumb.setColorFilter(binding.root.context.getColor(R.color.colorPrimary))
                binding.ivThumb.setPadding(12, 12, 12, 12)
                bindPageCount()
                return
            }
            binding.ivThumb.clearColorFilter()
            binding.ivThumb.setPadding(2, 2, 2, 2)
            val cached = ThumbnailCache.bitmap(key)
            if (cached != null) {
                binding.ivThumb.setImageBitmap(cached)
                pageCount = ThumbnailCache.pages(key) ?: 0
                bindPageCount()
                return
            }
            binding.ivThumb.setImageResource(R.drawable.ic_pdf_file)
            bindPageCount()
            scope.launch {
                val (bmp, pages) = PrintJobRunner.thumbnailAndPages(file, 160)
                ThumbnailCache.put(key, bmp, pages)
                if (binding.ivThumb.tag == key) {
                    if (bmp != null) binding.ivThumb.setImageBitmap(bmp)
                    pageCount = pages
                    bindPageCount()
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(ItemScannedPdfBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_SELECTION)) holder.bindSelection(getItem(position))
        else super.onBindViewHolder(holder, position, payloads)
    }

    companion object {
        private const val PAYLOAD_SELECTION = "selection"
        private val DIFF = object : DiffUtil.ItemCallback<DocItem>() {
            override fun areItemsTheSame(a: DocItem, b: DocItem) = a.key == b.key
            override fun areContentsTheSame(a: DocItem, b: DocItem) = a == b
        }
    }
}
