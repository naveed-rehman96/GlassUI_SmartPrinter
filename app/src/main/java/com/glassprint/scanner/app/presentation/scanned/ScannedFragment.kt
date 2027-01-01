package com.glassprint.scanner.app.presentation.scanned

import androidx.recyclerview.widget.GridLayoutManager
import com.glassprint.scanner.app.util.ui.ScreenUtil
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.glassprint.scanner.app.App
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.FragmentScannedBinding
import com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity
import com.glassprint.scanner.app.presentation.printer.PrintCoordinator
import com.glassprint.scanner.app.presentation.scanner.activities.DocumentScannerActivity
import com.glassprint.scanner.app.presentation.tools.convert.DocumentConverterActivity
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.InputDialog
import com.glassprint.scanner.app.util.ui.OptionPickerBottomSheet
import com.glassprint.scanner.app.util.ui.PickerOption
import com.glassprint.scanner.app.util.ui.UiFeedback
import com.google.android.material.tabs.TabLayout
import java.io.File

class ScannedFragment : Fragment() {

    private enum class Sort { NEWEST, OLDEST, NAME, SIZE }

    private var _binding: FragmentScannedBinding? = null
    private val binding get() = _binding!!

    private lateinit var adapter: ScannedPdfAdapter
    private var showOffice = false
    private var query = ""
    private var sort = Sort.NEWEST
    private var allItems: List<DocItem> = emptyList()
    private val selected = LinkedHashSet<String>()
    private val selectionMode get() = selected.isNotEmpty()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentScannedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        sort = runCatching { Sort.valueOf(App.preferenceSingleton.getStringPrefrences(KEY_SORT)) }.getOrDefault(Sort.NEWEST)

        adapter = ScannedPdfAdapter(
            scope = viewLifecycleOwner.lifecycleScope,
            onOpen = { item -> openFile(item.file) },
            onMore = { item, anchor -> showMoreMenu(item, anchor) },
            onToggleSelect = { file -> toggleSelection(file) },
            onStartSelect = { file -> toggleSelection(file) }
        )
        binding.rvPdfs.layoutManager = GridLayoutManager(requireContext(), ScreenUtil.spanCount(requireContext()))
        binding.rvPdfs.adapter = adapter
        binding.rvPdfs.itemAnimator = null
        attachSwipeActions()
        purgeTrash()

        binding.tabScannedType.apply {
            addTab(newTab().setText(R.string.scanned_tab_pdf))
            addTab(newTab().setText(R.string.scanned_tab_office))
            addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) {
                    showOffice = tab.position == 1
                    clearSelection()
                    refreshList()
                }
                override fun onTabUnselected(tab: TabLayout.Tab) {}
                override fun onTabReselected(tab: TabLayout.Tab) {}
            })
        }

        binding.etSearch.doAfterTextChanged {
            query = it?.toString()?.trim().orEmpty()
            binding.btnSearchClear.visibility = if (query.isEmpty()) View.GONE else View.VISIBLE
            applyFilter()
        }
        binding.btnSearchClear.setOnClickListener { binding.etSearch.setText("") }
        binding.btnSort.setOnClickListener { showSortPicker() }

        binding.btnSelClose.setOnClickListener { clearSelection() }
        binding.btnSelAll.setOnClickListener { selectAllVisible() }
        binding.btnSelShare.setOnClickListener { shareFiles(selectedFiles()) }
        binding.btnSelDelete.setOnClickListener { deleteWithUndo(selectedFiles()); clearSelection() }

    }

    // MainActivity keeps all tabs added and only hide()s them, so onResume also runs while this
    // tab is hidden. List the files only when it is actually on screen.
    override fun onResume() {
        super.onResume()
        if (!isHidden) refreshList()
    }

    override fun onHiddenChanged(hidden: Boolean) {
        super.onHiddenChanged(hidden)
        if (hidden) {
            if (_binding != null) clearSelection()
        } else if (_binding != null) {
            refreshList()
        }
    }

    // ---- list state -------------------------------------------------------------------------

    private fun refreshList() {
        if (_binding == null) return
        // Scans and saved documents live in scanned_pdfs; PDF tool / converter output lives in pdf_tools_output.
        // The PDF tab shows PDFs, the Office tab shows converted Word/Excel/PowerPoint files.
        val filesDir = requireContext().filesDir
        val extensions = if (showOffice) OFFICE_EXTENSIONS else PDF_EXTENSIONS
        val localFiles = listOf("scanned_pdfs", "pdf_tools_output").flatMap { name ->
            File(filesDir, name).listFiles { f -> f.isFile && f.extension.lowercase() in extensions }
                ?.toList().orEmpty()
        }
        allItems = localFiles.map { DocItem(it, it.length(), it.lastModified()) }
        selected.retainAll(localFiles.map { it.absolutePath }.toSet())
        applyFilter()
    }

    private fun applyFilter() {
        val visible = allItems
            .filter { query.isEmpty() || it.title.contains(query, ignoreCase = true) }
            .let { list ->
                when (sort) {
                    Sort.NEWEST -> list.sortedByDescending { it.modified }
                    Sort.OLDEST -> list.sortedBy { it.modified }
                    Sort.NAME -> list.sortedBy { it.title.lowercase() }
                    Sort.SIZE -> list.sortedByDescending { it.size }
                }
            }
        adapter.submitList(visible)
        adapter.setSelection(selectionMode, selected)
        renderSelectionBar()

        val noFilesAtAll = allItems.isEmpty()
        val empty = visible.isEmpty()
        binding.llEmpty.visibility = if (empty) View.VISIBLE else View.GONE
        binding.rvPdfs.visibility = if (empty) View.GONE else View.VISIBLE
        if (noFilesAtAll) {
            binding.llEmpty.setIcon(R.drawable.ic_nav_scanned)
            binding.llEmpty.setTitle(if (showOffice) R.string.no_office_docs else R.string.no_scanned_docs)
            binding.llEmpty.setMessage(R.string.empty_scanned_msg)
            if (showOffice) binding.llEmpty.clearAction()
            else binding.llEmpty.setAction(R.string.empty_scan_now) {
                startActivity(Intent(requireContext(), DocumentScannerActivity::class.java))
            }
        } else if (empty) {
            binding.llEmpty.setIcon(R.drawable.ic_search)
            binding.llEmpty.setTitle(R.string.files_no_results_title)
            binding.llEmpty.setMessage(R.string.files_no_results_msg)
            binding.llEmpty.setAction(R.string.action_clear_search) { binding.etSearch.setText("") }
        }
    }

    private fun feedback(message: Int, kind: FeedbackKind) {
        context?.let { UiFeedback.show(it, message, kind) }
    }

    private fun showSortPicker() {
        val title = getString(R.string.files_sort_title)
        val options = listOf(
            PickerOption(Sort.NEWEST.name, getString(R.string.sort_newest)),
            PickerOption(Sort.OLDEST.name, getString(R.string.sort_oldest)),
            PickerOption(Sort.NAME.name, getString(R.string.sort_name)),
            PickerOption(Sort.SIZE.name, getString(R.string.sort_size))
        )
        OptionPickerBottomSheet().apply {
            this.title = title
            this.options = options
            selectedId = sort.name
            onSelected = {
                sort = Sort.valueOf(it.id)
                App.preferenceSingleton.saveStringPreferences(KEY_SORT, sort.name)
                applyFilter()
            }
        }.show(childFragmentManager, OptionPickerBottomSheet.TAG)
    }

    // ---- selection --------------------------------------------------------------------------

    private fun toggleSelection(file: File) {
        if (!selected.add(file.absolutePath)) selected.remove(file.absolutePath)
        adapter.setSelection(selectionMode, selected)
        renderSelectionBar()
    }

    private fun selectAllVisible() {
        adapter.currentList.map { it.file }.forEach { selected.add(it.absolutePath) }
        adapter.setSelection(selectionMode, selected)
        renderSelectionBar()
    }

    private fun clearSelection() {
        selected.clear()
        adapter.setSelection(false, selected)
        renderSelectionBar()
    }

    private fun renderSelectionBar() {
        binding.barSelection.visibility = if (selectionMode) View.VISIBLE else View.GONE
        binding.tvSelCount.text = resources.getQuantityString(R.plurals.plural_selected, selected.size, selected.size)
    }

    private fun selectedFiles(): List<File> =
        adapter.currentList.map { it.file }.filter { it.absolutePath in selected }

    // ---- per-file actions -------------------------------------------------------------------

    private fun showMoreMenu(item: DocItem, anchor: View) {
        val file = item.file
        PopupMenu(requireContext(), anchor).apply {
            fun add(label: Int, action: () -> Unit) {
                menu.add(label).setOnMenuItemClickListener { action(); true }
            }
            add(R.string.share) { shareFiles(listOf(file)) }
            if (item.extension == "pdf") {
                add(R.string.print) {
                    PrintCoordinator.print(requireActivity() as AppCompatActivity, file, file.nameWithoutExtension)
                }
            }
            add(R.string.rename) { renameItem(item) }
            add(R.string.delete_file) { deleteWithUndo(listOf(file)) }
            show()
        }
    }

    private fun renameItem(item: DocItem) {
        val file = item.file
        val extension = file.name.substringAfterLast('.', "pdf")
        val oldName = file.name.substringBeforeLast('.')
        InputDialog.show(
            requireContext(), R.string.rename_file_title, R.string.rename_hint, oldName,
            R.string.rename,
            validate = { name ->
                when {
                    name.isEmpty() -> R.string.err_name_empty
                    name.any { it in ILLEGAL_NAME_CHARS } -> R.string.err_name_invalid
                    File(file.parentFile, "$name.$extension")
                        .let { it.exists() && !it.name.equals(file.name, true) } -> R.string.err_name_exists
                    else -> null
                }
            },
            onConfirm = { name ->
                if (file.renameTo(File(file.parentFile, "$name.$extension"))) {
                    feedback(R.string.msg_renamed, FeedbackKind.SUCCESS)
                    refreshList()
                } else {
                    feedback(R.string.err_generic_friendly, FeedbackKind.ERROR)
                }
            }
        )
    }

    private fun shareFiles(files: List<File>) {
        if (files.isEmpty()) return
        val ctx = requireContext()
        try {
            val uris = ArrayList(files.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.provider", it) })
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
            intent.type = if (files.all { it.extension.equals("pdf", true) }) "application/pdf" else "*/*"
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(intent, null))
        } catch (e: Exception) {
            UiFeedback.show(ctx, R.string.msg_share_failed, FeedbackKind.ERROR)
        }
    }

    /** Parks files in a trash folder so the Snackbar "Undo" can bring them back; stale trash is purged later. */
    private fun deleteWithUndo(files: List<File>) {
        if (files.isEmpty()) return
        purgeTrash()
        val trash = File(requireContext().filesDir, TRASH_DIR).also { it.mkdirs() }
        val parked = mutableListOf<Pair<File, File>>() // original -> parked copy
        files.forEachIndexed { index, file ->
            val target = File(trash, "${System.currentTimeMillis()}_${index}_${file.name}")
            if (file.renameTo(target)) parked += file to target else file.delete()
        }
        refreshList()
        val message = resources.getQuantityString(R.plurals.plural_files_deleted, files.size, files.size)
        UiFeedback.show(
            requireContext(), message, FeedbackKind.INFO,
            actionLabel = getString(R.string.action_undo)
        ) {
            parked.forEach { (original, copy) -> if (copy.exists()) copy.renameTo(original) }
            if (_binding != null) refreshList()
        }
    }

    private fun purgeTrash() {
        val cutoff = System.currentTimeMillis() - TRASH_TTL_MS
        File(requireContext().filesDir, TRASH_DIR).listFiles()
            ?.filter { it.lastModified() < cutoff }
            ?.forEach { it.delete() }
    }

    private fun openFile(file: File) {
        val ctx = requireContext()
        if (file.extension.equals("pdf", ignoreCase = true)) {
            startActivity(PdfPreviewActivity.createIntent(ctx, file, file.nameWithoutExtension, goHome = false))
            return
        }
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, DocumentConverterActivity.getMimeForExtension(file.extension))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, file.name))
        } catch (e: Exception) {
            UiFeedback.show(ctx, R.string.toast_no_pdf_viewer, FeedbackKind.INFO)
        }
    }

    // ---- swipe: left = delete (undoable), right = share -------------------------------------

    private fun attachSwipeActions() {
        val deleteBg = ColorDrawable(ContextCompat.getColor(requireContext(), R.color.fbError))
        val shareBg = ColorDrawable(ContextCompat.getColor(requireContext(), R.color.colorPrimaryDark))
        val deleteIcon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_fb_delete)!!.mutate().apply { setTint(Color.WHITE) }
        val shareIcon = ContextCompat.getDrawable(requireContext(), R.drawable.ic_set_share)!!.mutate().apply { setTint(Color.WHITE) }

        val callback = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder) =
                if (selectionMode) 0 else super.getSwipeDirs(rv, vh)

            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val file = adapter.currentList.getOrNull(vh.bindingAdapterPosition)?.file ?: return
                if (direction == ItemTouchHelper.LEFT) {
                    deleteWithUndo(listOf(file))
                } else {
                    adapter.notifyItemChanged(vh.bindingAdapterPosition)
                    shareFiles(listOf(file))
                }
            }

            override fun onChildDraw(
                c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isActive: Boolean
            ) {
                val item = vh.itemView
                val margin = (10 * resources.displayMetrics.density).toInt()
                val (bg, icon) = if (dX > 0) shareBg to shareIcon else deleteBg to deleteIcon
                if (dX != 0f) {
                    if (dX > 0) bg.setBounds(item.left, item.top, item.left + dX.toInt(), item.bottom - margin)
                    else bg.setBounds(item.right + dX.toInt(), item.top, item.right, item.bottom - margin)
                    bg.draw(c)
                    val size = (24 * resources.displayMetrics.density).toInt()
                    val top = item.top + (item.height - margin - size) / 2
                    val left = if (dX > 0) item.left + margin * 2 else item.right - margin * 2 - size
                    icon.setBounds(left, top, left + size, top + size)
                    icon.draw(c)
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isActive)
            }
        }
        ItemTouchHelper(callback).attachToRecyclerView(binding.rvPdfs)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        val PDF_EXTENSIONS = setOf("pdf")
        val OFFICE_EXTENSIONS = setOf("docx", "xlsx", "pptx")
        const val TRASH_DIR = "trash"
        const val TRASH_TTL_MS = 30_000L
        const val KEY_SORT = "scanned_sort"
        const val ILLEGAL_NAME_CHARS = "/\\:*?\"<>|"
    }
}
