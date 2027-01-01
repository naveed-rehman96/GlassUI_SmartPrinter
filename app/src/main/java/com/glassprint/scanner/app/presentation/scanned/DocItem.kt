package com.glassprint.scanner.app.presentation.scanned

import java.io.File

/** One document row. Size and date are snapshots, so the list notices when a file changes. */
data class DocItem(
    val file: File,
    val size: Long,
    val modified: Long
) {
    val extension: String get() = file.extension.lowercase()
    val title: String get() = if (extension == "pdf") file.nameWithoutExtension else file.name

    /** Identifies the row in the list. */
    val key: String get() = file.absolutePath
}
