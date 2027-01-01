package com.glassprint.scanner.app.presentation.print

import android.content.Context

enum class ColorMode { COLOR, BLACK_WHITE }

enum class PrintQuality(val rasterWidthPx: Int, val jpegQuality: Int) {
    DRAFT(1240, 75),
    STANDARD(1654, 90),
    HIGH(2480, 95)
}

/** What the user picked in the print sheet. [fromPage]/[toPage] are 1-based and only used when [allPages] is false. */
data class PrintSettings(
    val copies: Int = 1,
    val colorMode: ColorMode = ColorMode.COLOR,
    val quality: PrintQuality = PrintQuality.STANDARD,
    val allPages: Boolean = true,
    val fromPage: Int = 1,
    val toPage: Int = 1
)

/** Remembers copies-independent defaults (color mode and quality) between print jobs. */
object PrintSettingsStore {
    private const val PREFS = "print_settings"

    fun load(context: Context): PrintSettings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return PrintSettings(
            colorMode = runCatching { ColorMode.valueOf(p.getString("color", "")!!) }.getOrDefault(ColorMode.COLOR),
            quality = runCatching { PrintQuality.valueOf(p.getString("quality", "")!!) }.getOrDefault(PrintQuality.STANDARD)
        )
    }

    fun save(context: Context, settings: PrintSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("color", settings.colorMode.name)
            .putString("quality", settings.quality.name)
            .apply()
    }
}
