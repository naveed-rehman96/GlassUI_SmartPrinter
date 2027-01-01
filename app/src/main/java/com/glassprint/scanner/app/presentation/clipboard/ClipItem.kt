package com.glassprint.scanner.app.presentation.clipboard

import java.util.UUID

data class ClipItem(
    val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    val imagePath: String? = null,
    var timestamp: Long = System.currentTimeMillis(),
    var isPinned: Boolean = false,
    var isFavorite: Boolean = false,
    var isLocked: Boolean = false,
    var category: String = CATEGORY_GENERAL
) {
    companion object {
        const val CATEGORY_GENERAL = "General"
        const val CATEGORY_WORK = "Work"
        const val CATEGORY_PERSONAL = "Personal"
        const val CATEGORY_LINKS = "Links"
        const val CATEGORY_PRIVATE = "Private"

        val ALL_CATEGORIES = listOf(
            CATEGORY_GENERAL,
            CATEGORY_WORK,
            CATEGORY_PERSONAL,
            CATEGORY_LINKS,
            CATEGORY_PRIVATE
        )

        fun detectCategory(text: String, fallback: String = CATEGORY_GENERAL): String {
            val trimmed = text.trim()
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("www.", ignoreCase = true)
            ) {
                return CATEGORY_LINKS
            }
            return fallback
        }
    }
}
