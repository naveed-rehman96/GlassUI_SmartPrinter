package com.glassprint.scanner.app.presentation.pdfedit

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import java.io.File

/** Renders pages of one PDF version; keeps one open [PdfRenderer] (which is not thread-safe) and a bitmap cache. */
class PageRenderer(file: File, private val version: Int) {

    private val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = PdfRenderer(fd)
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
    }

    val pageCount: Int = renderer.pageCount

    /** Displayed (rotation applied) size of every page, in points. */
    val sizes: List<Pair<Int, Int>> = (0 until pageCount).map { i ->
        renderer.openPage(i).use { it.width to it.height }
    }

    fun cached(index: Int, widthPx: Int): Bitmap? = cache.get("$version:$index:$widthPx")

    @Synchronized
    fun render(index: Int, widthPx: Int): Bitmap? {
        cached(index, widthPx)?.let { return it }
        if (index !in 0 until pageCount) return null
        return try {
            renderer.openPage(index).use { page ->
                val h = (widthPx * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                cache.put("$version:$index:$widthPx", bmp)
                bmp
            }
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun close() {
        runCatching { renderer.close() }
        runCatching { fd.close() }
        cache.evictAll()
    }
}
