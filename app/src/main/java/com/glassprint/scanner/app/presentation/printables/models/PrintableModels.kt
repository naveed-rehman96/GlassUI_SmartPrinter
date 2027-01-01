package com.glassprint.scanner.app.presentation.printables.models

data class PrintableCategory(
    val name: String,
    val count: Int,
    val items: List<PrintableItem>
)

data class PrintableItem(
    val url: String,
    val categoryName: String,
    val index: Int
)
