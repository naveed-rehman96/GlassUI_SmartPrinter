package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import java.io.File

/**
 * Non-destructive editing: the original is copied to v0 and every operation writes a new version
 * file, which gives unlimited undo / redo and lets the user discard everything at the end.
 */
class PdfEditSession(context: Context, val original: File) {

    private val dir = File(context.cacheDir, "pdf_edit/${System.nanoTime()}").also { it.mkdirs() }
    private val versions = ArrayList<File>()
    private var cursor = 0

    init {
        val v0 = File(dir, "v0.pdf")
        original.copyTo(v0, overwrite = true)
        versions += v0
    }

    val current: File get() = versions[cursor]
    val versionIndex: Int get() = cursor
    val isDirty: Boolean get() = cursor > 0
    val canUndo: Boolean get() = cursor > 0
    val canRedo: Boolean get() = cursor < versions.size - 1

    /** A fresh, not yet registered output file for the next operation. */
    fun nextFile(): File = File(dir, "v${System.nanoTime()}.pdf")

    fun push(file: File) {
        while (versions.size > cursor + 1) versions.removeAt(versions.size - 1).delete() // drop redo branch
        versions += file
        cursor = versions.size - 1
    }

    fun undo(): Boolean = if (canUndo) { cursor--; true } else false
    fun redo(): Boolean = if (canRedo) { cursor++; true } else false

    fun cleanup() {
        dir.deleteRecursively()
    }
}
