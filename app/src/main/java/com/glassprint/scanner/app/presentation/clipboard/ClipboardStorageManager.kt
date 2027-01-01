package com.glassprint.scanner.app.presentation.clipboard

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

class ClipboardStorageManager(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    enum class AutoClearOption(val label: String, val durationMs: Long) {
        NEVER("Never (Keep all clips)", 0L),
        ONE_HOUR("After 1 Hour", 60 * 60 * 1000L),
        ONE_DAY("After 1 Day", 24 * 60 * 60 * 1000L),
        SEVEN_DAYS("After 7 Days", 7 * 24 * 60 * 60 * 1000L)
    }

    fun getClips(): MutableList<ClipItem> {
        val json = prefs.getString(KEY_CLIPS, null) ?: return mutableListOf()
        val list: MutableList<ClipItem> = try {
            val type = object : TypeToken<MutableList<ClipItem>>() {}.type
            gson.fromJson(json, type) ?: mutableListOf()
        } catch (e: Exception) {
            mutableListOf()
        }
        return purgeExpiredIfNeeded(list)
    }

    fun saveClips(clips: List<ClipItem>) {
        val sorted = sortClips(clips)
        prefs.edit().putString(KEY_CLIPS, gson.toJson(sorted)).apply()
    }

    fun addOrBumpClip(newItem: ClipItem): MutableList<ClipItem> {
        val list = getClips()
        // Avoid exact duplicate text clip if not an image clip
        if (newItem.imagePath == null && newItem.text.isNotBlank()) {
            val existingIndex = list.indexOfFirst {
                it.imagePath == null && it.text.equals(newItem.text, ignoreCase = false)
            }
            if (existingIndex >= 0) {
                val existing = list[existingIndex]
                existing.timestamp = System.currentTimeMillis()
                if (newItem.category != ClipItem.CATEGORY_GENERAL) {
                    existing.category = newItem.category
                }
                if (newItem.isLocked) {
                    existing.isLocked = true
                }
                saveClips(list)
                return sortClips(list)
            }
        }
        list.add(0, newItem)
        saveClips(list)
        return sortClips(list)
    }

    fun updateClip(updated: ClipItem): MutableList<ClipItem> {
        val list = getClips()
        val idx = list.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            list[idx] = updated
            saveClips(list)
        }
        return sortClips(list)
    }

    fun deleteClip(clipId: String): MutableList<ClipItem> {
        val list = getClips()
        val item = list.find { it.id == clipId }
        item?.imagePath?.let { path ->
            try { File(path).delete() } catch (_: Exception) {}
        }
        list.removeAll { it.id == clipId }
        saveClips(list)
        return sortClips(list)
    }

    fun deleteAllClips(keepPinned: Boolean): MutableList<ClipItem> {
        val list = getClips()
        val toRemove = if (keepPinned) list.filter { !it.isPinned } else list
        toRemove.forEach { item ->
            item.imagePath?.let { path ->
                try { File(path).delete() } catch (_: Exception) {}
            }
        }
        val remaining = if (keepPinned) list.filter { it.isPinned }.toMutableList() else mutableListOf()
        saveClips(remaining)
        return sortClips(remaining)
    }

    fun getAutoClearOption(): AutoClearOption {
        val name = prefs.getString(KEY_AUTO_CLEAR, AutoClearOption.NEVER.name)
        return try {
            AutoClearOption.valueOf(name ?: AutoClearOption.NEVER.name)
        } catch (_: Exception) {
            AutoClearOption.NEVER
        }
    }

    fun setAutoClearOption(option: AutoClearOption) {
        prefs.edit().putString(KEY_AUTO_CLEAR, option.name).apply()
    }

    fun getPrivatePin(): String? = prefs.getString(KEY_PRIVATE_PIN, null)

    fun setPrivatePin(pin: String?) {
        prefs.edit().putString(KEY_PRIVATE_PIN, pin).apply()
    }

    fun getLastAutoCapturedText(): String? = prefs.getString(KEY_LAST_AUTO_CAPTURED, null)

    fun setLastAutoCapturedText(text: String?) {
        prefs.edit().putString(KEY_LAST_AUTO_CAPTURED, text).apply()
    }

    /**
     * Automatically captures the current system clipboard text if it is new
     * (hasn't been auto-captured before). Returns true if a new clip was added.
     */
    fun autoCaptureFromSystemClipboard(
        context: Context,
        defaultCategory: String = ClipItem.CATEGORY_GENERAL
    ): Boolean {
        return try {
            val cm = context.getSystemService( android.content.ClipboardManager::class.java) ?: return false
            val clip = cm.primaryClip ?: return false
            if (clip.itemCount == 0) return false

            val item = clip.getItemAt(0)
            val rawText = item.coerceToText(context)?.toString()?.trim().orEmpty()
            if (rawText.isEmpty()) return false

            val lastCaptured = getLastAutoCapturedText()
            if (rawText == lastCaptured) {
                return false
            }

            setLastAutoCapturedText(rawText)

            val list = getClips()
            val alreadyExists = list.any { it.imagePath == null && it.text == rawText }
            if (alreadyExists) {
                return false
            }

            val category = ClipItem.detectCategory(rawText, defaultCategory)
            val newClip = ClipItem(
                text = rawText,
                category = category,
                isLocked = category == ClipItem.CATEGORY_PRIVATE
            )
            list.add(0, newClip)
            saveClips(list)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun purgeExpiredIfNeeded(list: MutableList<ClipItem>): MutableList<ClipItem> {
        val option = getAutoClearOption()
        if (option == AutoClearOption.NEVER || option.durationMs <= 0L) {
            return sortClips(list)
        }
        val cutoff = System.currentTimeMillis() - option.durationMs
        val expired = list.filter { !it.isPinned && !it.isFavorite && it.timestamp < cutoff }
        if (expired.isNotEmpty()) {
            expired.forEach { item ->
                item.imagePath?.let { path ->
                    try { File(path).delete() } catch (_: Exception) {}
                }
            }
            list.removeAll(expired.toSet())
            prefs.edit().putString(KEY_CLIPS, gson.toJson(sortClips(list))).apply()
        }
        return sortClips(list)
    }

    private fun sortClips(clips: List<ClipItem>): MutableList<ClipItem> {
        return clips.sortedWith(
            compareByDescending<ClipItem> { it.isPinned }
                .thenByDescending { it.timestamp }
        ).toMutableList()
    }

    companion object {
        private const val PREFS_NAME = "glass_print_clipboard_prefs"
        private const val KEY_CLIPS = "saved_clips_v1"
        private const val KEY_AUTO_CLEAR = "auto_clear_option"
        private const val KEY_PRIVATE_PIN = "private_lock_pin"
        private const val KEY_LAST_AUTO_CAPTURED = "last_auto_captured_text"
    }
}
