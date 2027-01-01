package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.format.DateFormat
import android.text.format.Formatter
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityPdfEditorBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.main.MainActivity
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import com.glassprint.scanner.app.util.ui.AppDialog
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.InputDialog
import com.glassprint.scanner.app.util.ui.OptionPickerBottomSheet
import com.glassprint.scanner.app.util.ui.PickerOption
import com.glassprint.scanner.app.util.ui.ScreenUtil
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Date

/**
 * Full PDF editor: Pages (rotate / delete / duplicate / reorder / split / add / merge), Annotate
 * (select, signature, draw, highlight, underline, strikeout, text), Preview, Reader and Files.
 * Work happens on a private copy; nothing touches the original until the user saves.
 */
class PdfEditorActivity : AppCompatActivity(), ViewerHost {

    private lateinit var binding: ActivityPdfEditorBinding
    private val vm: PdfEditViewModel by viewModels()

    private lateinit var gridAdapter: PageGridAdapter
    private lateinit var viewerAdapter: ViewerPageAdapter
    private val viewerState = ViewerState()
    private var reorderTouchHelper: ItemTouchHelper? = null

    private val pickPdfs = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) mergeIn(uris)
    }
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) addPhotoPage(uri)
    }

    private val pickSignatureImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) importSignature(uri)
    }

    /** Set when opened from a Tools card (Sign PDF / Watermark): the result is saved as a new file of this type. */
    private val toolType by lazy { intent.getStringExtra(EXTRA_TOOL_TYPE) }
    private val toolOutput by lazy { File(PdfToolsHelper.getOutputDir(this), "${toolType}_${System.currentTimeMillis()}.pdf") }
    private var toolOutputRegistered = false

    private val scannedDir get() = File(filesDir, "scanned_pdfs").also { it.mkdirs() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ScreenUtil.applyOrientationPolicy(this)
        binding = ActivityPdfEditorBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.editorNav) { v, insets ->
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, 0)
            insets
        }

        val path = intent.getStringExtra(EXTRA_PATH)
        val source = path?.let(::File)?.takeIf { it.exists() }
        if (source == null) {
            UiFeedback.show(this, R.string.toast_pdf_not_found, FeedbackKind.ERROR)
            finish()
            return
        }
        binding.tvFileName.text = source.nameWithoutExtension
        if (vm.tabId == 0) vm.tabId = R.id.pe_nav_pages
        vm.init(source)

        setupPagesTab()
        setupViewer()
        setupReader()
        setupFiles()
        setupToolStrip()
        setupChrome()
        observeViewModel()

        binding.editorNav.selectedItemId = vm.tabId
        showTab(vm.tabId)

        if (savedInstanceState == null) {
            when (intent.getStringExtra(EXTRA_START_ACTION)) {
                ACTION_SIGN -> {
                    binding.editorNav.selectedItemId = R.id.pe_nav_annotate
                    binding.root.post { onToolClicked(EditTool.SIGNATURE) }
                }
                ACTION_WATERMARK -> binding.root.post { showWatermarkDialog() }
            }
        }
    }

    // ---- chrome: back, undo / redo, done, tabs ----------------------------------------------

    private fun setupChrome() {
        binding.btnBack.setOnClickListener {
            handleBack()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                handleBack()
            }
        })
        binding.btnDone.setOnClickListener {
            if (vm.isDirty) askSave(fromDone = true) else finish()
        }
        binding.btnUndo.setOnClickListener { undo() }
        binding.btnRedo.setOnClickListener { redo() }
        binding.editorNav.setOnItemSelectedListener { item ->
            showTab(item.itemId)
            true
        }
        vm.store.onChanged = {
            viewerAdapter.refreshVisible(binding.rvViewer)
            updateUndoRedo()
        }

    }

    private fun handleBack() {
        when {
            gridAdapter.reordering -> endReorder(apply = false)
            vm.isDirty -> askSave()
            else -> finish()
        }
    }

    private fun annotating() = vm.tabId == R.id.pe_nav_annotate

    private fun undo() {
        if (annotating() && vm.store.canUndo) {
            viewerState.selected = null
            vm.store.undo()
        } else vm.undoDoc()
        updateUndoRedo()
    }

    private fun redo() {
        if (annotating() && vm.store.canRedo) vm.store.redo() else vm.redoDoc()
        updateUndoRedo()
    }

    private fun updateUndoRedo() {
        val canUndo = if (annotating()) vm.store.canUndo || vm.canUndoDoc else vm.canUndoDoc
        val canRedo = if (annotating()) vm.store.canRedo || vm.canRedoDoc else vm.canRedoDoc
        binding.btnUndo.alpha = if (canUndo) 1f else 0.35f
        binding.btnRedo.alpha = if (canRedo) 1f else 0.35f
        binding.btnUndo.isEnabled = canUndo
        binding.btnRedo.isEnabled = canRedo
    }

    private fun showTab(id: Int) {
        vm.tabId = id
        if (gridAdapter.reordering) endReorder(apply = false)
        val pages = id == R.id.pe_nav_pages
        val viewer = id == R.id.pe_nav_annotate || id == R.id.pe_nav_preview
        binding.panelPages.visibility = if (pages) View.VISIBLE else View.GONE
        binding.panelViewer.visibility = if (viewer) View.VISIBLE else View.GONE
        binding.panelReader.visibility = if (id == R.id.pe_nav_reader) View.VISIBLE else View.GONE
        binding.panelFiles.visibility = if (id == R.id.pe_nav_files) View.VISIBLE else View.GONE

        when (id) {
            R.id.pe_nav_annotate -> {
                viewerState.interactive = true
                binding.barAnnotate.visibility = View.VISIBLE
                applyTool(vm.tool)
            }
            R.id.pe_nav_preview -> {
                viewerState.interactive = false
                viewerState.selected = null
                binding.barAnnotate.visibility = View.GONE
                binding.tvViewerNote.setText(R.string.pe_preview_note)
                binding.tvViewerNote.visibility = View.VISIBLE
                viewerAdapter.refreshVisible(binding.rvViewer)
            }
            R.id.pe_nav_pages -> vm.commitAnnotations()
            R.id.pe_nav_reader -> vm.commitAnnotations { renderReader() }
            R.id.pe_nav_files -> vm.commitAnnotations { refreshFiles() }
        }
        updateUndoRedo()
    }

    private fun observeViewModel() {
        vm.revision.observe(this) { rev ->
            if (rev == null || rev == 0) return@observe
            if (rev < 0) { finish(); return@observe }
            refreshAll()
        }
        vm.busy.observe(this) { busy ->
            binding.busyBar.visibility = if (busy) View.VISIBLE else View.INVISIBLE
            binding.editorNav.isEnabled = !busy
        }
        vm.message.observe(this) { m ->
            m ?: return@observe
            UiFeedback.show(this, m.text, m.kind, long = m.kind == FeedbackKind.ERROR, actionLabel = m.actionLabel, action = m.action)
            vm.consumeMessage()
        }
        vm.reader.observe(this) { renderReader() }
    }

    private fun refreshAll() {
        val count = vm.pageCount
        gridAdapter.submit(count)
        viewerState.selected = null
        viewerState.selectedPage = -1
        viewerAdapter.submit(count)
        if (vm.focusedPage != null && vm.focusedPage!! >= count) vm.focusedPage = null
        gridAdapter.focused = vm.focusedPage
        updateUndoRedo()
        if (vm.tabId == R.id.pe_nav_files) refreshFiles()
        if (vm.tabId == R.id.pe_nav_reader) renderReader()
    }

    // ---- Pages tab --------------------------------------------------------------------------

    private fun setupPagesTab() {
        gridAdapter = PageGridAdapter(
            scope = lifecycleScope,
            renderer = { vm.renderer },
            onFocus = { page ->
                vm.focusedPage = if (vm.focusedPage == page) null else page
                gridAdapter.focused = vm.focusedPage
            },
            onEdit = { page, anchor -> showPageMenu(page, anchor) }
        )
        gridAdapter.setHasStableIds(true)
        binding.rvPages.layoutManager = GridLayoutManager(this, ScreenUtil.spanCount(this, 170).coerceAtLeast(2))
        binding.rvPages.adapter = gridAdapter

        binding.actSplit.setOnClickListener { showSplitSheet() }
        binding.actAdd.setOnClickListener { showAddSheet() }
        binding.actMerge.setOnClickListener { pickPdfs.launch(arrayOf("application/pdf")) }
        binding.actReorder.setOnClickListener { startReorder() }
        binding.actWatermark.setOnClickListener { showWatermarkDialog() }
        binding.btnReorderCancel.setOnClickListener { endReorder(apply = false) }
        binding.btnReorderApply.setOnClickListener { endReorder(apply = true) }
    }

    private fun showPageMenu(page: Int, anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add(0, 1, 0, R.string.pe_page_rotate_right)
            menu.add(0, 2, 1, R.string.pe_page_rotate_left)
            menu.add(0, 3, 2, R.string.pe_page_duplicate)
            menu.add(0, 4, 3, R.string.pe_page_extract)
            menu.add(0, 5, 4, R.string.pe_page_annotate)
            menu.add(0, 6, 5, R.string.pe_page_delete)
            setOnMenuItemClickListener {
                when (it.itemId) {
                    1 -> vm.perform { i, o -> PdfEditOps.rotatePage(this@PdfEditorActivity, i, o, page, 90) }
                    2 -> vm.perform { i, o -> PdfEditOps.rotatePage(this@PdfEditorActivity, i, o, page, -90) }
                    3 -> duplicatePage(page)
                    4 -> exportPages(listOf(page))
                    5 -> annotatePage(page)
                    6 -> deletePage(page)
                }
                true
            }
            show()
        }
    }

    private fun duplicatePage(page: Int) {
        val n = vm.pageCount
        vm.perform { i, o ->
            val order = (0 until n).flatMap { if (it == page) listOf(it, it) else listOf(it) }
            PdfEditOps.rebuild(this, i, o, order)
        }
    }

    private fun deletePage(page: Int) {
        val n = vm.pageCount
        if (n <= 1) {
            UiFeedback.show(this, R.string.pe_cannot_delete_last, FeedbackKind.WARNING)
            return
        }
        vm.perform(onDone = {
            vm.post(vm.string(R.string.msg_file_deleted), FeedbackKind.INFO, vm.string(R.string.action_undo)) { vm.undoDoc() }
        }) { i, o -> PdfEditOps.rebuild(this, i, o, (0 until n).filter { it != page }) }
    }

    private fun annotatePage(page: Int) {
        binding.editorNav.selectedItemId = R.id.pe_nav_annotate
        binding.rvViewer.post { binding.rvViewer.scrollToPosition(page) }
    }

    private fun exportPages(pages: List<Int>) {
        val base = vm.original.nameWithoutExtension
        vm.export(block = { cur ->
            val label = if (pages.size == 1) "p${pages[0] + 1}" else "p${pages.first() + 1}-${pages.last() + 1}"
            val out = uniqueFile(scannedDir, "${base}_$label")
            PdfEditOps.rebuild(this, cur, out, pages)
            listOf(out)
        }, onDone = { files ->
            vm.post(vm.string(R.string.pe_extract_done), FeedbackKind.SUCCESS, vm.string(R.string.ui_open)) { openResult(files.first()) }
        })
    }

    private fun showWatermarkDialog() {
        WatermarkDialog.show(this) { spec ->
            vm.perform(onDone = {
                vm.post(vm.string(R.string.pe_wm_done), FeedbackKind.SUCCESS)
            }) { i, o -> PdfEditOps.addWatermark(this, i, o, spec) }
        }
    }

    private fun showSplitSheet() {
        val sheetTitle = getString(R.string.pe_split_title)
        val opts = listOf(
            PickerOption("range", getString(R.string.pe_split_range), getString(R.string.pe_split_range_desc), R.drawable.ic_pe_split),
            PickerOption("all", getString(R.string.pe_split_all), getString(R.string.pe_split_all_desc), R.drawable.ic_pe_pages)
        )
        OptionPickerBottomSheet().apply {
            title = sheetTitle
            options = opts
            onSelected = { if (it.id == "range") askRange() else splitAll() }
        }.show(supportFragmentManager, OptionPickerBottomSheet.TAG)
    }

    private fun askRange() {
        val total = vm.pageCount
        InputDialog.show(
            this, R.string.pe_split_range, R.string.pe_split_range_hint, if (total > 1) "1-$total" else "1",
            R.string.pe_extract_button,
            validate = { if (parseRange(it, total) == null) R.string.pe_range_invalid else null },
            onConfirm = { text -> parseRange(text, total)?.let { exportPages(it.toList()) } }
        )
    }

    private fun parseRange(text: String, total: Int): IntRange? {
        val m = Regex("^\\s*(\\d+)\\s*(?:[-–]\\s*(\\d+))?\\s*$").matchEntire(text) ?: return null
        val a = m.groupValues[1].toInt()
        val b = m.groupValues[2].ifEmpty { m.groupValues[1] }.toInt()
        if (a < 1 || b < a || b > total) return null
        return (a - 1) until b
    }

    private fun splitAll() {
        val base = vm.original.nameWithoutExtension
        val n = vm.pageCount
        vm.export(block = { cur ->
            (0 until n).map { i ->
                uniqueFile(scannedDir, "${base}_p${i + 1}").also { PdfEditOps.rebuild(this, cur, it, listOf(i)) }
            }
        }, onDone = { files ->
            vm.post(resources.getQuantityString(R.plurals.plural_files_saved, files.size, files.size), FeedbackKind.SUCCESS)
        })
    }

    private fun showAddSheet() {
        val after = vm.focusedPage
        val sheetTitle = getString(R.string.pe_add_title)
        val sheetSubtitle = if (after != null) getString(R.string.pe_add_after, after + 1) else getString(R.string.pe_add_end)
        val opts = listOf(
            PickerOption("blank", getString(R.string.pe_add_blank), getString(R.string.pe_add_blank_desc), R.drawable.ic_pe_add_page),
            PickerOption("photo", getString(R.string.pe_add_photo), getString(R.string.pe_add_photo_desc), R.drawable.ic_pe_preview)
        )
        OptionPickerBottomSheet().apply {
            title = sheetTitle
            subtitle = sheetSubtitle
            options = opts
            onSelected = {
                if (it.id == "blank") vm.perform { i, o -> PdfEditOps.addBlankPage(this@PdfEditorActivity, i, o, after) }
                else pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }.show(supportFragmentManager, OptionPickerBottomSheet.TAG)
    }

    private fun addPhotoPage(uri: Uri) {
        val after = vm.focusedPage
        vm.perform { i, o ->
            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: throw IllegalStateException("Unreadable image")
            PdfEditOps.addImagePage(this, i, o, after, bmp)
            bmp.recycle()
        }
    }

    private fun mergeIn(uris: List<Uri>) {
        val before = vm.pageCount
        vm.perform(onDone = {
            val added = vm.pageCount - before
            if (added > 0) vm.post(resources.getQuantityString(R.plurals.plural_pages_added, added, added), FeedbackKind.SUCCESS)
            else vm.post(vm.string(R.string.pe_merge_none), FeedbackKind.WARNING)
        }) { i, o ->
            val tmpDir = File(cacheDir, "pdf_edit_merge").also { it.mkdirs() }
            val copies = uris.mapIndexed { n, uri ->
                File(tmpDir, "m${System.nanoTime()}_$n.pdf").also { f ->
                    contentResolver.openInputStream(uri)?.use { input -> f.outputStream().use { input.copyTo(it) } }
                }
            }
            try {
                PdfEditOps.append(this, i, o, copies)
            } finally {
                copies.forEach { it.delete() }
            }
        }
    }

    private fun startReorder() {
        if (vm.pageCount < 2) return
        vm.commitAnnotations {
            gridAdapter.reordering = true
            binding.rvPages.setPadding(binding.rvPages.paddingLeft, (88 * resources.displayMetrics.density).toInt(), binding.rvPages.paddingRight, binding.rvPages.paddingBottom)
            binding.bannerReorder.visibility = View.VISIBLE
            binding.barPageActions.visibility = View.GONE
            val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT, 0
            ) {
                override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                    gridAdapter.move(vh.bindingAdapterPosition, target.bindingAdapterPosition)
                    return true
                }
                override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) = Unit
                override fun isLongPressDragEnabled() = true
            })
            helper.attachToRecyclerView(binding.rvPages)
            reorderTouchHelper = helper
        }
    }

    private fun endReorder(apply: Boolean) {
        val order = gridAdapter.order.toList()
        val changed = gridAdapter.isReordered()
        reorderTouchHelper?.attachToRecyclerView(null)
        reorderTouchHelper = null
        binding.bannerReorder.visibility = View.GONE
        binding.rvPages.setPadding(binding.rvPages.paddingLeft, (8 * resources.displayMetrics.density).toInt(), binding.rvPages.paddingRight, binding.rvPages.paddingBottom)
        binding.barPageActions.visibility = View.VISIBLE
        gridAdapter.reordering = false
        if (apply && changed) vm.perform { i, o -> PdfEditOps.rebuild(this, i, o, order) }
        else gridAdapter.submit(vm.pageCount)
    }

    // ---- Annotate / Preview -----------------------------------------------------------------

    private fun setupViewer() {
        val widthPx = (resources.displayMetrics.widthPixels * 1.2f).toInt().coerceIn(900, 1500)
        viewerAdapter = ViewerPageAdapter(lifecycleScope, { vm.renderer }, vm.store, viewerState, this, widthPx)
        binding.rvViewer.layoutManager = GridLayoutManager(this, ScreenUtil.spanCount(this, 560))
        binding.rvViewer.adapter = viewerAdapter
        binding.rvViewer.setItemViewCacheSize(4)
    }

    private val toolDefs = listOf(
        Triple(EditTool.SELECT, R.drawable.ic_pe_select, R.string.pe_tool_select),
        Triple(EditTool.SIGNATURE, R.drawable.ic_pe_signature, R.string.pe_tool_signature),
        Triple(EditTool.DRAW, R.drawable.ic_pe_draw, R.string.pe_tool_draw),
        Triple(EditTool.HIGHLIGHT, R.drawable.ic_pe_highlight, R.string.pe_tool_highlight),
        Triple(EditTool.UNDERLINE, R.drawable.ic_pe_underline, R.string.pe_tool_underline),
        Triple(EditTool.STRIKEOUT, R.drawable.ic_pe_strike, R.string.pe_tool_strikeout),
        Triple(EditTool.TEXT, R.drawable.ic_pe_text, R.string.pe_tool_text)
    )

    private fun setupToolStrip() {
        val density = resources.displayMetrics.density
        toolDefs.forEach { (tool, icon, label) ->
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = (60 * density).toInt()
                minimumWidth = (72 * density).toInt()
                setPadding((8 * density).toInt(), (6 * density).toInt(), (8 * density).toInt(), (6 * density).toInt())
                tag = tool
                isClickable = true
                isFocusable = true
                contentDescription = getString(label)
                setOnClickListener { onToolClicked(tool) }
            }
            item.addView(ImageView(this).apply {
                setImageResource(icon)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams((24 * density).toInt(), (24 * density).toInt())
            })
            item.addView(TextView(this).apply {
                text = getString(label)
                textSize = 11f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(0, (3 * density).toInt(), 0, 0)
            })
            binding.llTools.addView(item)
        }
        buildColorDots()
    }

    private fun onToolClicked(tool: EditTool) {
        if (tool == EditTool.SIGNATURE) {
            SignatureDialog.show(this, vm.signature, onImport = {
                pickSignatureImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { bmp ->
                vm.signature = bmp
                applyTool(EditTool.SIGNATURE)
                UiFeedback.show(this, R.string.pe_guide_tap_page_signature, FeedbackKind.INFO)
            }
            return
        }
        applyTool(tool)
        if (tool == EditTool.TEXT) {
            UiFeedback.show(this, R.string.pe_guide_tap_page_text, FeedbackKind.INFO)
        }
    }

    private fun applyTool(tool: EditTool) {
        vm.tool = tool
        viewerState.tool = tool
        viewerState.color = vm.toolColors[tool] ?: Color.BLACK
        if (tool != EditTool.SELECT && tool != EditTool.TEXT) {
            viewerState.selected = null
            viewerState.selectedPage = -1
        }
        val ink = ContextCompat.getColor(this, R.color.colorPrimary)
        val muted = ContextCompat.getColor(this, R.color.colorTextSecondary)
        for (i in 0 until binding.llTools.childCount) {
            val item = binding.llTools.getChildAt(i) as LinearLayout
            val active = item.tag == tool
            item.setBackgroundResource(if (active) R.drawable.glass_icon_tile else 0)
            (item.getChildAt(0) as ImageView).setColorFilter(if (active) ink else muted)
            (item.getChildAt(1) as TextView).setTextColor(if (active) ink else muted)
        }
        binding.tvToolHint.setText(
            when (tool) {
                EditTool.SELECT -> R.string.pe_hint_select
                EditTool.SIGNATURE -> R.string.pe_guide_tap_page_signature
                EditTool.DRAW -> R.string.pe_hint_draw
                EditTool.TEXT -> R.string.pe_guide_tap_page_text
                else -> R.string.pe_hint_mark
            }
        )
        updateViewerGuideBanner()
        binding.llColors.visibility = if (tool in vm.toolColors.keys) View.VISIBLE else View.GONE
        buildColorDots()
        viewerAdapter.refreshVisible(binding.rvViewer)
    }

    private fun updateViewerGuideBanner() {
        if (vm.tabId != R.id.pe_nav_annotate) return
        val guideRes = when {
            vm.tool == EditTool.TEXT -> R.string.pe_guide_tap_page_text
            vm.tool == EditTool.SIGNATURE -> R.string.pe_guide_tap_page_signature
            viewerState.selected != null -> R.string.pe_guide_move_resize
            else -> 0
        }
        if (guideRes != 0) {
            binding.tvViewerNote.setText(guideRes)
            binding.tvViewerNote.visibility = View.VISIBLE
        } else {
            binding.tvViewerNote.visibility = View.GONE
        }
    }

    private val palette by lazy {
        listOf(
            Color.BLACK to R.string.pe_color_black, Color.parseColor("#E53935") to R.string.pe_color_red,
            Color.parseColor("#1E88E5") to R.string.pe_color_blue, Color.parseColor("#43A047") to R.string.pe_color_green,
            Color.parseColor("#FFD600") to R.string.pe_color_yellow, Color.parseColor("#FB8C00") to R.string.pe_color_orange
        )
    }

    private fun buildColorDots() {
        val density = resources.displayMetrics.density
        binding.llColors.removeAllViews()
        val current = vm.toolColors[vm.tool]
        palette.forEach { (color, name) ->
            val selected = color == current
            val dot = View(this).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(((if (selected) 3 else 1) * density).toInt(), ContextCompat.getColor(context, if (selected) R.color.colorPrimary else R.color.colorBorder))
                }
                contentDescription = getString(R.string.pe_color, getString(name))
                layoutParams = LinearLayout.LayoutParams((26 * density).toInt(), (26 * density).toInt()).also {
                    it.marginStart = (8 * density).toInt()
                    it.topMargin = (4 * density).toInt(); it.bottomMargin = (4 * density).toInt()
                }
                setOnClickListener {
                    vm.toolColors[vm.tool] = color
                    viewerState.color = color
                    if (vm.tool == EditTool.TEXT) {
                        (viewerState.selected as? PdfAnnotation.Text)?.let { selectedText ->
                            selectedText.color = color
                        }
                        UiFeedback.show(this@PdfEditorActivity, R.string.pe_guide_tap_page_text, FeedbackKind.INFO)
                    }
                    buildColorDots()
                    viewerAdapter.refreshVisible(binding.rvViewer)
                }
            }
            binding.llColors.addView(dot)
        }
    }

    private fun visiblePage(): Int {
        val lm = binding.rvViewer.layoutManager as GridLayoutManager
        val full = lm.findFirstCompletelyVisibleItemPosition()
        return if (full >= 0) full else lm.findFirstVisibleItemPosition().coerceAtLeast(0)
    }

    private fun importSignature(uri: Uri) {
        lifecycleScope.launch {
            val ink = withContext(Dispatchers.Default) {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }?.let { SignatureDialog.fromPhoto(it) }
                }.getOrNull()
            }
            if (ink == null) {
                UiFeedback.show(this@PdfEditorActivity, R.string.pe_sig_import_failed, FeedbackKind.ERROR)
            } else {
                vm.signature = ink
                applyTool(EditTool.SIGNATURE)
                UiFeedback.show(this@PdfEditorActivity, R.string.pe_guide_tap_page_signature, FeedbackKind.INFO)
            }
        }
    }

    private fun placeSignature(bmp: android.graphics.Bitmap, page: Int = visiblePage(), nx: Float = 0.45f, ny: Float = 0.45f) {
        val widthNorm = 0.4f
        val x = (nx - widthNorm / 2f).coerceIn(0.05f, 1f - widthNorm - 0.05f)
        val y = (ny - 0.08f).coerceIn(0.05f, 0.85f)
        val sig = PdfAnnotation.Signature(bmp, x, y, widthNorm)
        viewerState.selectedPage = page
        viewerState.selected = sig
        vm.store.add(page, sig)
        applyTool(EditTool.SELECT)
    }

    // ViewerHost
    override fun onAdd(page: Int, annotation: PdfAnnotation) {
        vm.store.add(page, annotation)
    }

    override fun onSignatureTap(page: Int, nx: Float, ny: Float) {
        val bmp = vm.signature
        if (bmp != null) {
            placeSignature(bmp, page, nx, ny)
        } else {
            onToolClicked(EditTool.SIGNATURE)
        }
    }

    override fun onTextTap(page: Int, nx: Float, ny: Float) {
        showAddTextDialog(page, nx, ny)
    }

    private fun showAddTextDialog(page: Int, nx: Float, ny: Float) {
        InputDialog.show(
            this, R.string.pe_text_title, R.string.pe_text_hint, "", R.string.pe_add_button,
            validate = { text ->
                when {
                    text.isBlank() -> R.string.pe_text_empty
                    !PdfEditOps.isSupportedText(text) -> R.string.pe_text_latin
                    else -> null
                }
            },
            onConfirm = { text ->
                val t = PdfAnnotation.Text(nx.coerceIn(0.05f, 0.85f), ny.coerceIn(0.05f, 0.90f), text, 0.04f, vm.toolColors[EditTool.TEXT] ?: Color.BLACK)
                viewerState.selectedPage = page
                viewerState.selected = t
                vm.store.add(page, t)
                applyTool(EditTool.SELECT)
            }
        )
    }

    override fun onMoved(annotation: PdfAnnotation, dx: Float, dy: Float) = vm.store.moved(annotation, dx, dy)
    override fun onResized(annotation: PdfAnnotation, before: Float, after: Float) = vm.store.resized(annotation, before, after)

    override fun onDelete(page: Int, annotation: PdfAnnotation) {
        viewerState.selected = null
        vm.store.remove(page, annotation)
        updateViewerGuideBanner()
    }

    override fun onSelection(page: Int, annotation: PdfAnnotation?) {
        viewerState.selectedPage = if (annotation == null) -1 else page
        viewerState.selected = annotation
        updateViewerGuideBanner()
        viewerAdapter.refreshVisible(binding.rvViewer)
    }

    // ---- Reader -----------------------------------------------------------------------------

    private fun setupReader() {
        binding.tvReader.textSize = vm.readerSizeSp
        binding.btnTextSmaller.setOnClickListener { changeReaderSize(-2f) }
        binding.btnTextLarger.setOnClickListener { changeReaderSize(2f) }
    }

    private fun changeReaderSize(delta: Float) {
        vm.readerSizeSp = (vm.readerSizeSp + delta).coerceIn(12f, 30f)
        binding.tvReader.textSize = vm.readerSizeSp
    }

    private fun renderReader() {
        if (vm.tabId != R.id.pe_nav_reader) return
        val pages = vm.reader.value
        if (pages == null) {
            binding.readerProgress.visibility = View.VISIBLE
            binding.svReader.visibility = View.INVISIBLE
            binding.readerEmpty.visibility = View.GONE
            vm.loadReaderText()
            return
        }
        binding.readerProgress.visibility = View.GONE
        if (pages.all { it.isBlank() }) {
            binding.readerEmpty.visibility = View.VISIBLE
            binding.svReader.visibility = View.GONE
            binding.barReader.visibility = View.GONE
        } else {
            binding.readerEmpty.visibility = View.GONE
            binding.svReader.visibility = View.VISIBLE
            binding.barReader.visibility = View.VISIBLE
            binding.tvReader.text = pages.withIndex().filter { it.value.isNotBlank() }
                .joinToString("\n\n") { (i, text) -> "— ${getString(R.string.pe_page_label, i + 1)} —\n$text" }
        }
    }

    // ---- Files ------------------------------------------------------------------------------

    private fun setupFiles() {
        binding.btnFilesSave.setOnClickListener { saveOverOriginal { finishAfterSave() } }
        binding.btnFilesCopy.setOnClickListener { askCopyName() }
    }

    private fun refreshFiles() {
        if (!vm.ready) return
        val current = vm.current
        binding.tvFilesName.text = vm.original.name
        val modified = DateFormat.getMediumDateFormat(this).format(Date(if (vm.isDirty) System.currentTimeMillis() else vm.original.lastModified()))
        binding.tvFilesMeta.text = listOf(
            "${getString(R.string.pe_files_pages)}: ${vm.pageCount}",
            "${getString(R.string.pe_files_size)}: ${Formatter.formatShortFileSize(this, current.length())}",
            "${getString(R.string.pe_files_modified)}: $modified"
        ).joinToString("\n")
        binding.tvFilesStatus.setText(if (vm.isDirty) R.string.pe_files_unsaved else R.string.pe_files_all_saved)
        binding.btnFilesSave.isEnabled = vm.isDirty
        lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { vm.renderer?.render(0, 220) }
            if (bmp != null) binding.ivFilesThumb.setImageBitmap(bmp)
        }
    }

    /**
     * Every save ends the flow in one place. A tool result (sign, watermark) opens its preview,
     * where it can be shared or printed; an edited document goes back Home.
     */
    private fun finishAfterSave(message: Int = R.string.pe_saved, saved: File = toolOutput) {
        if (toolType != null) {
            openResult(saved)
            finish()
        } else {
            startActivity(MainActivity.homeIntent(this, getString(message)))
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun saveOverOriginal(onSaved: () -> Unit) {
        val type = toolType
        if (type == null) {
            vm.saveTo(vm.original) { ok ->
                if (ok) {
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_PATH, vm.original.absolutePath))
                    onSaved()
                }
            }
            return
        }
        // Tool mode: the original is only a temporary copy of the picked file, so write a new PDF instead.
        vm.saveTo(toolOutput) { ok ->
            if (ok) {
                toolOutputRegistered = true
                onSaved()
            }
        }
    }

    private fun askCopyName() {
        val base = vm.original.nameWithoutExtension
        InputDialog.show(
            this, R.string.pe_files_copy_title, R.string.rename_hint, "${base}_edited", R.string.pe_files_save_copy,
            validate = { name ->
                when {
                    name.isEmpty() -> R.string.err_name_empty
                    name.any { it in "/\\:*?\"<>|" } -> R.string.err_name_invalid
                    else -> null
                }
            },
            onConfirm = { name ->
                val target = uniqueFile(scannedDir, name)
                vm.saveTo(target) { ok ->
                    if (ok) finishAfterSave(R.string.pe_saved_copy, target)
                }
            }
        )
    }

    private fun openResult(file: File) =
        startActivity(PdfPreviewActivity.createIntent(this, file, file.nameWithoutExtension))

    private fun askSave(fromDone: Boolean = false) {
        AppDialog.with(this)
            .kind(if (fromDone) FeedbackKind.INFO else FeedbackKind.WARNING)
            .title(if (fromDone) R.string.pe_save_title else R.string.pe_discard_title)
            .message(if (fromDone) R.string.pe_save_msg else R.string.pe_discard_msg)
            .primary(R.string.pe_discard_save) {
                saveOverOriginal { finishAfterSave() }
            }
            .tonal(R.string.pe_files_save_copy) { binding.editorNav.selectedItemId = R.id.pe_nav_files; askCopyName() }
            .secondary(R.string.pe_discard_discard) { finish() }
            .show()
    }

    private fun uniqueFile(dir: File, base: String): File {
        var f = File(dir, "$base.pdf")
        var n = 1
        while (f.exists()) f = File(dir, "$base ($n).pdf").also { n++ }
        return f
    }

    companion object {
        const val EXTRA_PATH = "extra_pdf_path"

        const val EXTRA_START_ACTION = "extra_start_action"
        const val EXTRA_TOOL_TYPE = "extra_tool_type"
        const val ACTION_SIGN = "sign"
        const val ACTION_WATERMARK = "watermark"

        fun createIntent(context: Context, file: File): Intent =
            Intent(context, PdfEditorActivity::class.java).putExtra(EXTRA_PATH, file.absolutePath)

        /** Opens [file] straight into a Tools-card workflow; the result is saved as a new "[toolType]" PDF. */
        fun createToolIntent(context: Context, file: File, action: String, toolType: String): Intent =
            createIntent(context, file).putExtra(EXTRA_START_ACTION, action).putExtra(EXTRA_TOOL_TYPE, toolType)
    }
}
