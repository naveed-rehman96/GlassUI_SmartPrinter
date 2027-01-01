package com.glassprint.scanner.app.presentation.scanner.tensor

import java.io.File

/**
 * In-memory store for a single scan session.
 *
 * Holds the ordered list of captured/cropped page file paths for the current scan.
 * The scanner activity clears this on every fresh start; [com.glassprint.scanner.app.presentation.scanner.activities.ScannedPagesActivity]
 * reads from it to build the review grid.
 *
 * All mutations happen on the main thread (activity/UI calls only), so no
 * synchronization is needed.
 */
object ScanSessionManager {

    private val pages = mutableListOf<String>()

    val count: Int get() = pages.size
    val isEmpty: Boolean get() = pages.isEmpty()

    fun addPage(path: String) {
        pages.add(path)
    }

    /** Removes the page at [index], deletes its temp file, and returns the path. */
    fun removePage(index: Int): String? {
        if (index !in pages.indices) return null
        val path = pages.removeAt(index)
        File(path).delete()
        return path
    }

    fun getPages(): List<String> = pages.toList()

    fun clear() {
        pages.forEach { File(it).delete() }
        pages.clear()
    }
}
