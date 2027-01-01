package com.glassprint.scanner.app.presentation.pdfedit

import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ItemPePageBinding
import com.glassprint.scanner.app.databinding.ItemPeViewerPageBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads a page bitmap into [target] off the main thread; stale results for recycled views are ignored. */
private fun loadInto(
    scope: CoroutineScope,
    renderer: PageRenderer?,
    index: Int,
    widthPx: Int,
    target: ImageView,
    previous: Job?,
    onLoaded: (() -> Unit)? = null
): Job? {
    previous?.cancel()
    renderer ?: return null
    renderer.cached(index, widthPx)?.let {
        target.setImageBitmap(it)
        onLoaded?.invoke()
        return null
    }
    target.setImageDrawable(null)
    return scope.launch {
        val bmp: Bitmap? = withContext(Dispatchers.IO) { renderer.render(index, widthPx) }
        if (bmp != null) {
            target.setImageBitmap(bmp)
            onLoaded?.invoke()
        }
    }
}

private fun ratio(sizes: List<Pair<Int, Int>>?, index: Int): String {
    val (w, h) = sizes?.getOrNull(index) ?: (3 to 4)
    return "$w:$h"
}

// ---- Pages tab: thumbnail grid ------------------------------------------------------------

class PageGridAdapter(
    private val scope: CoroutineScope,
    private val renderer: () -> PageRenderer?,
    private val onFocus: (Int) -> Unit,
    private val onEdit: (Int, View) -> Unit
) : RecyclerView.Adapter<PageGridAdapter.Holder>() {

    /** Display order -> page index. Identity unless the user is reordering. */
    var order: MutableList<Int> = mutableListOf()
        private set
    var focused: Int? = null
        set(value) { val old = field; field = value; old?.let { notifyPageChanged(it) }; value?.let { notifyPageChanged(it) } }
    var reordering = false
        set(value) { field = value; notifyDataSetChanged() }

    fun submit(count: Int) {
        order = MutableList(count) { it }
        notifyDataSetChanged()
    }

    fun move(from: Int, to: Int) {
        order.add(to, order.removeAt(from))
        notifyItemMoved(from, to)
    }

    fun isReordered() = order != order.sorted()

    private fun notifyPageChanged(page: Int) {
        val pos = order.indexOf(page)
        if (pos >= 0) notifyItemChanged(pos, PAYLOAD_FOCUS)
    }

    inner class Holder(val b: ItemPePageBinding) : RecyclerView.ViewHolder(b.root) {
        var job: Job? = null
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemPePageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = order.size
    override fun getItemId(position: Int) = order[position].toLong()

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val page = order[position]
        val r = renderer()
        val lp = holder.b.ivThumb.layoutParams as ConstraintLayout.LayoutParams
        lp.dimensionRatio = ratio(r?.sizes, page)
        holder.b.ivThumb.layoutParams = lp
        holder.b.tvNumber.text = (position + 1).toString()
        holder.b.root.contentDescription = holder.itemView.context.getString(R.string.pe_page_label, position + 1)
        holder.b.btnEdit.visibility = if (reordering) View.GONE else View.VISIBLE
        holder.job = loadInto(scope, r, page, THUMB_WIDTH, holder.b.ivThumb, holder.job)
        bindFocus(holder, page)
        holder.b.frame.setOnClickListener { if (!reordering) onFocus(page) }
        holder.b.btnEdit.setOnClickListener { onEdit(page, holder.b.btnEdit) }
    }

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: MutableList<Any>) {
        if (payloads.contains(PAYLOAD_FOCUS)) bindFocus(holder, order[position])
        else super.onBindViewHolder(holder, position, payloads)
    }

    private fun bindFocus(holder: Holder, page: Int) {
        holder.b.frame.setBackgroundResource(
            if (!reordering && page == focused) R.drawable.bg_page_thumb_focus else R.drawable.bg_thumb_frame
        )
    }

    override fun onViewRecycled(holder: Holder) {
        holder.job?.cancel()
    }

    companion object {
        private const val PAYLOAD_FOCUS = "focus"
        private const val THUMB_WIDTH = 360
    }
}

// ---- Annotate / Preview: scrolling full-width pages with an overlay ------------------------

/** Shared, mutable viewer settings that every page overlay reads. */
class ViewerState {
    var interactive = false
    var tool = EditTool.SELECT
    var color = 0
    var selectedPage = -1
    var selected: PdfAnnotation? = null
}

interface ViewerHost {
    fun onAdd(page: Int, annotation: PdfAnnotation)
    fun onTextTap(page: Int, nx: Float, ny: Float)
    fun onSignatureTap(page: Int, nx: Float, ny: Float)
    fun onMoved(annotation: PdfAnnotation, dx: Float, dy: Float)
    fun onResized(annotation: PdfAnnotation, before: Float, after: Float)
    fun onDelete(page: Int, annotation: PdfAnnotation)
    fun onSelection(page: Int, annotation: PdfAnnotation?)
}

class ViewerPageAdapter(
    private val scope: CoroutineScope,
    private val renderer: () -> PageRenderer?,
    private val store: AnnotationStore,
    private val state: ViewerState,
    private val host: ViewerHost,
    private val widthPx: Int
) : RecyclerView.Adapter<ViewerPageAdapter.Holder>() {

    private var count = 0

    fun submit(pages: Int) { count = pages; notifyDataSetChanged() }

    inner class Holder(val b: ItemPeViewerPageBinding) : RecyclerView.ViewHolder(b.root) {
        val overlay = AnnotationOverlayView(b.root.context)
        var job: Job? = null
        var page = -1

        init {
            b.pageFrame.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            overlay.onAdd = { host.onAdd(page, it) }
            overlay.onTextTap = { x, y -> host.onTextTap(page, x, y) }
            overlay.onSignatureTap = { x, y -> host.onSignatureTap(page, x, y) }
            overlay.onMoved = { a, dx, dy -> host.onMoved(a, dx, dy) }
            overlay.onResized = { a, before, after -> host.onResized(a, before, after) }
            overlay.onDelete = { host.onDelete(page, it) }
            overlay.onSelectionChanged = { host.onSelection(page, it) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(ItemPeViewerPageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount() = count

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val r = renderer()
        holder.page = position
        val lp = holder.b.pageFrame.layoutParams as ConstraintLayout.LayoutParams
        lp.dimensionRatio = ratio(r?.sizes, position)
        holder.b.pageFrame.layoutParams = lp
        holder.job = loadInto(scope, r, position, widthPx, holder.b.ivPage, holder.job)
        configure(holder)
    }

    fun configure(holder: Holder) {
        holder.overlay.annotations = store.forPage(holder.page)
        holder.overlay.interactive = state.interactive
        holder.overlay.tool = state.tool
        holder.overlay.drawColor = state.color
        holder.overlay.selected = if (state.selectedPage == holder.page) state.selected else null
    }

    /** Re-applies tool / selection / annotation changes to every page currently on screen. */
    fun refreshVisible(recycler: RecyclerView) {
        for (i in 0 until recycler.childCount) {
            val h = recycler.getChildViewHolder(recycler.getChildAt(i)) as? Holder ?: continue
            configure(h)
            h.overlay.invalidate()
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.job?.cancel()
    }
}
