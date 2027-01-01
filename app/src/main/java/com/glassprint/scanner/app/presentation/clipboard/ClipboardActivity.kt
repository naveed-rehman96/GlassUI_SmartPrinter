package com.glassprint.scanner.app.presentation.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.databinding.ActivityClipboardBinding
import com.glassprint.scanner.app.util.ui.AppDialog
import com.glassprint.scanner.app.util.ui.FeedbackKind
import com.glassprint.scanner.app.util.ui.UiFeedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class ClipboardActivity : AppCompatActivity() {

    private enum class FilterTab {
        ALL, PINNED, FAVORITES, GENERAL, WORK, PERSONAL, LINKS, PRIVATE
    }

    private lateinit var binding: ActivityClipboardBinding
    private lateinit var storage: ClipboardStorageManager
    private lateinit var adapter: ClipboardAdapter

    private var selectedInputCategory: String = ClipItem.CATEGORY_GENERAL
    private var activeFilterTab: FilterTab = FilterTab.ALL
    private var searchQuery: String = ""
    private var isPrivateSessionUnlocked: Boolean = false
    private var lastAutoReplacedInternalCopy: String? = null

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (storage.autoCaptureFromSystemClipboard(this, selectedInputCategory)) {
            refreshClipsList()
        }
        refreshClipHint()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityClipboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        storage = ClipboardStorageManager(this)

        setupToolbar()
        setupInputCard()
        setupSearchBar()
        setupFilterTabs()
        setupRecyclerView()

        refreshClipsList()
    }

    private fun setupToolbar() {
        binding.btnBack.setOnClickListener { finish() }
        binding.btnMoreTop.setOnClickListener { view -> showTopMoreMenu(view) }
    }

    private fun setupInputCard() {
        binding.etClipInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !s.isNullOrBlank()
                binding.btnAddClip.setBackgroundResource(
                    if (hasText) R.drawable.glass_accent_circle
                    else R.drawable.glass_disabled_circle
                )
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.etClipInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addTypedClip()
                true
            } else {
                false
            }
        }

        binding.btnAddClip.setOnClickListener {
            addTypedClip()
        }

        binding.btnSelectCategory.setOnClickListener { view ->
            val popup = PopupMenu(this, view)
            ClipItem.ALL_CATEGORIES.forEachIndexed { index, category ->
                popup.menu.add(0, index, index, category)
            }
            popup.setOnMenuItemClickListener { menuItem ->
                val picked = ClipItem.ALL_CATEGORIES[menuItem.itemId]
                if (picked == ClipItem.CATEGORY_PRIVATE && storage.getPrivatePin() == null) {
                    showSetPinDialog {
                        selectedInputCategory = picked
                        binding.tvSelectedCategory.text = picked
                    }
                } else {
                    selectedInputCategory = picked
                    binding.tvSelectedCategory.text = picked
                }
                true
            }
            popup.show()
        }

        binding.btnPaste.setOnClickListener {
            pasteFromClipboard()
        }
    }

    private fun addTypedClip() {
        val raw = binding.etClipInput.text?.toString()?.trim().orEmpty()
        if (raw.isEmpty()) {
            UiFeedback.show(this, R.string.msg_type_paste_first, FeedbackKind.WARNING)
            return
        }
        val category = ClipItem.detectCategory(raw, selectedInputCategory)
        val isLocked = category == ClipItem.CATEGORY_PRIVATE
        val newClip = ClipItem(
            text = raw,
            category = category,
            isLocked = isLocked
        )
        storage.addOrBumpClip(newClip)
        binding.etClipInput.setText("")
        hideKeyboard(binding.etClipInput)
        refreshClipsList()
        UiFeedback.show(this, getString(R.string.msg_saved_to_clipboard, category), FeedbackKind.SUCCESS)
    }

    private fun setupSearchBar() {
        binding.etSearchClips.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim().orEmpty()
                refreshClipsList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        binding.btnCloseSearch.setOnClickListener {
            binding.etSearchClips.setText("")
            searchQuery = ""
            binding.layoutSearchBar.visibility = View.GONE
            hideKeyboard(binding.etSearchClips)
            refreshClipsList()
        }
    }

    private fun setupFilterTabs() {
        val tabMap = mapOf(
            FilterTab.ALL to binding.tabAll,
            FilterTab.PINNED to binding.tabPinned,
            FilterTab.FAVORITES to binding.tabFavorites,
            FilterTab.GENERAL to binding.tabGeneral,
            FilterTab.WORK to binding.tabWork,
            FilterTab.PERSONAL to binding.tabPersonal,
            FilterTab.LINKS to binding.tabLinks,
            FilterTab.PRIVATE to binding.tabPrivate
        )

        tabMap.forEach { (tab, view) ->
            view.setOnClickListener {
                if (tab == FilterTab.PRIVATE && !isPrivateSessionUnlocked) {
                    requirePinUnlock {
                        selectFilterTab(tab, tabMap)
                    }
                } else {
                    selectFilterTab(tab, tabMap)
                }
            }
        }
    }

    private fun selectFilterTab(tab: FilterTab, tabMap: Map<FilterTab, TextView>) {
        activeFilterTab = tab
        tabMap.forEach { (t, tv) ->
            if (t == tab) {
                tv.setBackgroundResource(R.drawable.glass_chip_selected)
                tv.setTextColor(Color.WHITE)
            } else {
                tv.background = null
                tv.setTextColor(getColor(R.color.colorTextPrimary))
            }
        }
        refreshClipsList()
    }

    private fun setupRecyclerView() {
        adapter = ClipboardAdapter(
            isPrivateUnlocked = { isPrivateSessionUnlocked },
            onTogglePin = { item ->
                item.isPinned = !item.isPinned
                storage.updateClip(item)
                refreshClipsList()
                UiFeedback.show(this, if (item.isPinned) R.string.msg_pinned else R.string.msg_unpinned, FeedbackKind.INFO)
            },
            onToggleFavorite = { item ->
                item.isFavorite = !item.isFavorite
                storage.updateClip(item)
                refreshClipsList()
            },
            onCopy = { item ->
                withUnlockedClip(item) {
                    copyClipToSystem(item)
                }
            },
            onEdit = { item ->
                withUnlockedClip(item) {

                showEditClipDialog(item)
                }
            },
            onPrint = { item ->
                withUnlockedClip(item) {
                    convertAndPrintClip(item)

                }
            },
            onMore = { item, anchor ->
                showClipItemMoreMenu(item, anchor)
            },
            onCardClick = { item ->
                if (item.isLocked && !isPrivateSessionUnlocked) {
                    requirePinUnlock {
                        refreshClipsList()
                    }
                } else {
                    showFullClipDialog(item)
                }
            }
        )

        binding.rvClips.layoutManager = LinearLayoutManager(this)
        binding.rvClips.adapter = adapter
    }

    private fun refreshClipsList() {
        val allClips = storage.getClips()

        val filtered = allClips.filter { item ->
            val matchesTab = when (activeFilterTab) {
                FilterTab.ALL -> true
                FilterTab.PINNED -> item.isPinned
                FilterTab.FAVORITES -> item.isFavorite
                FilterTab.GENERAL -> item.category.equals(ClipItem.CATEGORY_GENERAL, ignoreCase = true)
                FilterTab.WORK -> item.category.equals(ClipItem.CATEGORY_WORK, ignoreCase = true)
                FilterTab.PERSONAL -> item.category.equals(ClipItem.CATEGORY_PERSONAL, ignoreCase = true)
                FilterTab.LINKS -> item.category.equals(ClipItem.CATEGORY_LINKS, ignoreCase = true)
                FilterTab.PRIVATE -> item.isLocked || item.category.equals(ClipItem.CATEGORY_PRIVATE, ignoreCase = true)
            }

            val matchesSearch = if (searchQuery.isEmpty()) {
                true
            } else if (item.isLocked && !isPrivateSessionUnlocked) {
                false
            } else {
                item.text.contains(searchQuery, ignoreCase = true) ||
                    item.category.contains(searchQuery, ignoreCase = true)
            }

            matchesTab && matchesSearch
        }

        adapter.submitList(filtered)

        if (filtered.isEmpty()) {
            binding.rvClips.visibility = View.GONE
            binding.layoutEmpty.visibility = View.VISIBLE
            if (searchQuery.isNotEmpty()) {
                binding.layoutEmpty.setTitle(R.string.clip_empty_title)
                binding.layoutEmpty.setMessage(R.string.clip_empty_desc)
                binding.layoutEmpty.setAction(R.string.action_clear_search) {
                    binding.etSearchClips.setText("")
                }
            } else {
                binding.layoutEmpty.setTitle(R.string.clipboard_empty_title)
                binding.layoutEmpty.setMessage(R.string.clipboard_empty_desc)
                binding.layoutEmpty.clearAction()
            }
        } else {
            binding.rvClips.visibility = View.VISIBLE
            binding.layoutEmpty.visibility = View.GONE
        }
    }

    private fun showTopMoreMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val autoClearCurrent = storage.getAutoClearOption()
        val hasPin = storage.getPrivatePin() != null

        popup.menu.add(0, 1, 1, "🔍 Search Clips")
        popup.menu.add(0, 2, 2, "🔄 Auto-Clear (${autoClearCurrent.label})")
        popup.menu.add(0, 3, 3, if (hasPin) "🔒 Change Private PIN" else "🔒 Set Private PIN")
        if (isPrivateSessionUnlocked) {
            popup.menu.add(0, 4, 4, "🔐 Lock Private Clips Now")
        }
        popup.menu.add(0, 5, 5, "🗑️ Delete All Clips")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    if (binding.layoutSearchBar.visibility == View.VISIBLE) {
                        binding.btnCloseSearch.performClick()
                    } else {
                        binding.layoutSearchBar.visibility = View.VISIBLE
                        binding.etSearchClips.requestFocus()
                    }
                    true
                }
                2 -> {
                    showAutoClearDialog()
                    true
                }
                3 -> {
                    if (hasPin && !isPrivateSessionUnlocked) {
                        requirePinUnlock { showSetPinDialog() }
                    } else {
                        showSetPinDialog()
                    }
                    true
                }
                4 -> {
                    isPrivateSessionUnlocked = false
                    if (activeFilterTab == FilterTab.PRIVATE) {
                        binding.tabAll.performClick()
                    } else {
                        refreshClipsList()
                    }
                    UiFeedback.show(this, R.string.msg_private_locked, FeedbackKind.SUCCESS)
                    true
                }
                5 -> {
                    showDeleteAllConfirmDialog()
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun showClipItemMoreMenu(item: ClipItem, anchor: View) {
        val popup = PopupMenu(this, anchor)
       // popup.menu.add(0, 1, 1, "📤 Share Clip")
        popup.menu.add(0, 2, 2, "📁 Change Category")
        popup.menu.add(
            0,
            3,
            3,
            if (item.isLocked) "🔓 Remove Private Lock" else "🔒 Lock Clip (Private)"
        )
        popup.menu.add(0, 4, 4, "🗑️ Delete Clip")

        popup.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                1 -> {
                    withUnlockedClip(item) { shareClip(item) }
                    true
                }
                2 -> {
                    withUnlockedClip(item) { showChangeCategoryDialog(item) }
                    true
                }
                3 -> {
                    toggleClipLock(item)
                    true
                }
                4 -> {
                    withUnlockedClip(item) {
                        val snapshot = storage.getClips().toList()
                        storage.deleteClip(item.id)
                        refreshClipsList()
                        UiFeedback.show(
                            this, R.string.msg_clip_deleted, FeedbackKind.INFO,
                            actionLabel = R.string.action_undo
                        ) {
                            storage.saveClips(snapshot)
                            refreshClipsList()
                        }
                    }
                    true
                }
                else -> false
            }
        }
        popup.show()
    }

    private fun copyClipToSystem(item: ClipItem) {
        if (item.text.isNotBlank()) {
            lastAutoReplacedInternalCopy = item.text
            storage.setLastAutoCapturedText(item.text)
            val cm = getSystemService(ClipboardManager::class.java)
            cm.setPrimaryClip(ClipData.newPlainText("Copied Clip", item.text))
            UiFeedback.show(this, R.string.msg_copied, FeedbackKind.SUCCESS)
        } else {
            UiFeedback.show(this, R.string.msg_image_clip_ready, FeedbackKind.SUCCESS)
        }
    }

    private fun shareClip(item: ClipItem) {
        if (item.text.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, item.text)
            }
            startActivity(Intent.createChooser(sendIntent, getString(R.string.chooser_share_clip)))
        } else {
            UiFeedback.show(this, R.string.msg_nothing_to_share, FeedbackKind.WARNING)
        }
    }

    private fun showEditClipDialog(item: ClipItem) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }

        val input = EditText(this).apply {
            setText(item.text)
            setSelection(item.text.length)
            minLines = 3
            maxLines = 8
            setBackgroundResource(R.drawable.glass_input_background)
            val p = (12 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        container.addView(input)

        AlertDialog.Builder(this)
            .setTitle(R.string.dlg_edit_clip)
            .setView(container)
            .setPositiveButton(R.string.save) { _, _ ->
                val newText = input.text?.toString()?.trim().orEmpty()
                if (newText.isNotEmpty()) {
                    item.text = newText
                    item.timestamp = System.currentTimeMillis()
                    storage.updateClip(item)
                    refreshClipsList()
                    UiFeedback.show(this, R.string.msg_clip_updated, FeedbackKind.SUCCESS)
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showChangeCategoryDialog(item: ClipItem) {
        val categories = ClipItem.ALL_CATEGORIES.toTypedArray()
        val currentIdx = categories.indexOfFirst { it.equals(item.category, ignoreCase = true) }
            .coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(R.string.dlg_select_category)
            .setSingleChoiceItems(categories, currentIdx) { dialog, which ->
                val chosen = categories[which]
                if (chosen == ClipItem.CATEGORY_PRIVATE && storage.getPrivatePin() == null) {
                    dialog.dismiss()
                    showSetPinDialog {
                        item.category = chosen
                        item.isLocked = true
                        storage.updateClip(item)
                        refreshClipsList()
                    }
                } else {
                    item.category = chosen
                    if (chosen == ClipItem.CATEGORY_PRIVATE) {
                        item.isLocked = true
                    }
                    storage.updateClip(item)
                    refreshClipsList()
                    dialog.dismiss()
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showFullClipDialog(item: ClipItem) {
        if (item.text.isBlank()) return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.dlg_clip_title, item.category))
            .setMessage(item.text)
            .setPositiveButton(R.string.copy) { _, _ -> copyClipToSystem(item) }
            .setNeutralButton(R.string.print) { _, _ -> convertAndPrintClip(item) }
            .setNegativeButton(R.string.cd_close, null)
            .show()
    }

    private fun showAutoClearDialog() {
        val options = ClipboardStorageManager.AutoClearOption.entries.toTypedArray()
        val labels = options.map { it.label }.toTypedArray()
        val currentIdx = options.indexOf(storage.getAutoClearOption()).coerceAtLeast(0)

        AlertDialog.Builder(this)
            .setTitle(R.string.dlg_auto_clear)
            .setSingleChoiceItems(labels, currentIdx) { dialog, which ->
                val selected = options[which]
                storage.setAutoClearOption(selected)
                refreshClipsList()
                UiFeedback.show(this, getString(R.string.msg_auto_clear_set, selected.label), FeedbackKind.SUCCESS)
                dialog.dismiss()
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showDeleteAllConfirmDialog() {
        val clips = storage.getClips()
        if (clips.isEmpty()) {
            UiFeedback.show(this, R.string.msg_clipboard_empty, FeedbackKind.SUCCESS)
            return
        }
        val hasPinned = clips.any { it.isPinned }
        val dialog = AppDialog.with(this)
            .kind(FeedbackKind.WARNING)
            .icon(R.drawable.ic_fb_delete)
            .title(R.string.dlg_delete_all_clips)
            .message(if (hasPinned) R.string.dlg_delete_all_pinned_msg else R.string.dlg_delete_all_msg)
            .primary(if (hasPinned) R.string.btn_delete_unpinned else R.string.btn_delete_all, destructive = true) {
                storage.deleteAllClips(keepPinned = hasPinned)
                refreshClipsList()
                UiFeedback.show(this, R.string.msg_clips_cleared, FeedbackKind.SUCCESS)
            }
        if (hasPinned) {
            dialog.tonal(R.string.btn_delete_everything) {
                storage.deleteAllClips(keepPinned = false)
                refreshClipsList()
                UiFeedback.show(this, R.string.msg_all_clips_deleted, FeedbackKind.SUCCESS)
            }
        }
        dialog.secondary(R.string.btn_cancel).show()
    }

    private fun toggleClipLock(item: ClipItem) {
        if (item.isLocked) {
            requirePinUnlock {
                item.isLocked = false
                if (item.category == ClipItem.CATEGORY_PRIVATE) {
                    item.category = ClipItem.CATEGORY_GENERAL
                }
                storage.updateClip(item)
                refreshClipsList()
                UiFeedback.show(this, R.string.msg_clip_unlocked, FeedbackKind.SUCCESS)
            }
        } else {
            if (storage.getPrivatePin() == null) {
                showSetPinDialog {
                    item.isLocked = true
                    storage.updateClip(item)
                    refreshClipsList()
                    UiFeedback.show(this, R.string.msg_clip_locked, FeedbackKind.SUCCESS)
                }
            } else {
                item.isLocked = true
                storage.updateClip(item)
                refreshClipsList()
                UiFeedback.show(this, R.string.msg_clip_locked, FeedbackKind.SUCCESS)
            }
        }
    }

    private fun withUnlockedClip(item: ClipItem, onReady: () -> Unit) {
        if (!item.isLocked || isPrivateSessionUnlocked) {
            onReady()
        } else {
            requirePinUnlock(onReady)
        }
    }

    private fun requirePinUnlock(onUnlocked: () -> Unit) {
        val savedPin = storage.getPrivatePin()
        if (savedPin == null) {
            showSetPinDialog(onUnlocked)
            return
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }

        val pinInput = EditText(this).apply {
            hint = getString(R.string.hint_enter_pin)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
            setBackgroundResource(R.drawable.glass_input_background)
            val p = (12 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        container.addView(pinInput)

        AlertDialog.Builder(this)
            .setTitle(R.string.dlg_unlock_private)
            .setView(container)
            .setPositiveButton(R.string.btn_unlock) { _, _ ->
                val entered = pinInput.text?.toString()?.trim().orEmpty()
                if (entered == savedPin) {
                    isPrivateSessionUnlocked = true
                    refreshClipsList()
                    onUnlocked()
                } else {
                    UiFeedback.show(this, R.string.msg_incorrect_pin, FeedbackKind.ERROR)
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    private fun showSetPinDialog(onPinSet: (() -> Unit)? = null) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
        }

        val pinInput = EditText(this).apply {
            hint = getString(R.string.hint_new_pin)
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(4))
            setBackgroundResource(R.drawable.glass_input_background)
            val p = (12 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        container.addView(pinInput)

        AlertDialog.Builder(this)
            .setTitle(R.string.dlg_set_pin_title)
            .setMessage(R.string.dlg_set_pin_msg)
            .setView(container)
            .setPositiveButton(R.string.btn_save_pin) { _, _ ->
                val pin = pinInput.text?.toString()?.trim().orEmpty()
                if (pin.length == 4) {
                    storage.setPrivatePin(pin)
                    isPrivateSessionUnlocked = true
                    UiFeedback.show(this, R.string.msg_pin_saved, FeedbackKind.SUCCESS)
                    onPinSet?.invoke()
                } else {
                    UiFeedback.show(this, R.string.msg_pin_4_digits, FeedbackKind.WARNING)
                }
            }
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
    }

    override fun onStart() {
        super.onStart()
        getSystemService(ClipboardManager::class.java)
            .addPrimaryClipChangedListener(clipChangedListener)
    }

    override fun onStop() {
        super.onStop()
        getSystemService(ClipboardManager::class.java)
            .removePrimaryClipChangedListener(clipChangedListener)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            if (storage.autoCaptureFromSystemClipboard(this, selectedInputCategory)) {
                refreshClipsList()
            }
            refreshClipHint()
        }
    }

    private fun refreshClipHint() {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = try { cm.primaryClip } catch (e: Exception) { null }
        if (clip == null || clip.itemCount == 0) {
            binding.tvClipHint.visibility = View.GONE
            return
        }

        val item = clip.getItemAt(0)
        val desc = cm.primaryClipDescription

        when {
            desc?.hasMimeType("image/*") == true -> {
                binding.tvClipHint.text = getString(R.string.clipboard_has_image)
                binding.tvClipHint.visibility = View.VISIBLE
            }
            desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true ||
                desc?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true -> {
                val raw = try { item.coerceToText(this)?.toString() } catch (e: Exception) { null } ?: ""
                if (raw.isNotBlank()) {
                    val preview = raw.trim().take(55).replace('\n', ' ')
                    binding.tvClipHint.text = "Ready to paste: \"$preview${if (raw.length > 55) "…" else ""}\""
                    binding.tvClipHint.visibility = View.VISIBLE
                } else {
                    binding.tvClipHint.visibility = View.GONE
                }
            }
            else -> {
                binding.tvClipHint.visibility = View.GONE
            }
        }
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = try { cm.primaryClip } catch (e: Exception) { null } ?: run {
            UiFeedback.show(this, R.string.clipboard_is_empty, FeedbackKind.WARNING)
            return
        }
        if (clip.itemCount == 0) {
            UiFeedback.show(this, R.string.clipboard_is_empty, FeedbackKind.WARNING)
            return
        }
        val item = clip.getItemAt(0)
        val desc = cm.primaryClipDescription

        if (desc?.hasMimeType("image/*") == true) {
            item.uri?.let { loadImageAndSaveClipAsync(it); return }
        }

        val uri = item.uri
        if (uri != null && safeGetMime(uri)?.startsWith("image/") == true) {
            loadImageAndSaveClipAsync(uri)
            return
        }

        val text = try { item.coerceToText(this)?.toString() } catch (e: Exception) { null }
        if (!text.isNullOrBlank()) {
            val trimmed = text.trim()
            binding.etClipInput.setText(trimmed)
            binding.etClipInput.setSelection(trimmed.length)
            binding.etClipInput.requestFocus()
        } else {
            UiFeedback.show(this, R.string.clipboard_read_failed, FeedbackKind.ERROR)
        }
    }

    private fun loadImageAndSaveClipAsync(uri: Uri) {
        binding.btnPaste.isEnabled = false
        CoroutineScope(Dispatchers.IO).launch {
            val savedPath = try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, 1200, 1200)
                opts.inJustDecodeBounds = false
                val bitmap = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
                if (bitmap != null) {
                    val dir = File(filesDir, "clipboard_images").apply { mkdirs() }
                    val outFile = File(dir, "clip_${UUID.randomUUID()}.png")
                    FileOutputStream(outFile).use { fos ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                    }
                    bitmap.recycle()
                    outFile.absolutePath
                } else null
            } catch (e: Exception) {
                null
            }

            withContext(Dispatchers.Main) {
                binding.btnPaste.isEnabled = true
                if (savedPath != null) {
                    val newClip = ClipItem(
                        text = "Pasted Image",
                        imagePath = savedPath,
                        category = selectedInputCategory,
                        isLocked = selectedInputCategory == ClipItem.CATEGORY_PRIVATE
                    )
                    storage.addOrBumpClip(newClip)
                    refreshClipsList()
                    UiFeedback.show(this@ClipboardActivity, R.string.msg_image_pasted, FeedbackKind.SUCCESS)
                } else {
                    UiFeedback.show(this@ClipboardActivity, R.string.clipboard_image_load_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun convertAndPrintClip(item: ClipItem) {
        binding.progressPdf.visibility = View.VISIBLE

        CoroutineScope(Dispatchers.IO).launch {
            val file: File? = try {
                if (!item.imagePath.isNullOrBlank() && File(item.imagePath).exists()) {
                    val bmp = BitmapFactory.decodeFile(item.imagePath)
                    if (bmp != null) {
                        val pdf = ClipboardPdfGenerator.generateImagePdf(this@ClipboardActivity, bmp)
                        bmp.recycle()
                        pdf
                    } else null
                } else if (item.text.isNotBlank()) {
                    ClipboardPdfGenerator.generateTextPdf(this@ClipboardActivity, item.text)
                } else {
                    null
                }
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }

            withContext(Dispatchers.Main) {
                binding.progressPdf.visibility = View.GONE
                if (file != null) {
                    startActivity(com.glassprint.scanner.app.presentation.pdf.PdfPreviewActivity.createIntent(this@ClipboardActivity, file, getString(R.string.clipboard)))
                } else {
                    UiFeedback.show(this@ClipboardActivity, R.string.pdf_generation_failed, FeedbackKind.ERROR)
                }
            }
        }
    }

    private fun hideKeyboard(view: View) {
        val imm = getSystemService(InputMethodManager::class.java)
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun safeGetMime(uri: Uri): String? =
        try { contentResolver.getType(uri) } catch (e: Exception) { null }

    private fun calcSampleSize(w: Int, h: Int, maxW: Int, maxH: Int): Int {
        var s = 1
        while (w / s > maxW || h / s > maxH) s *= 2
        return s
    }

    override fun onResume() {
        super.onResume()
        refreshClipsList()

    }
}
