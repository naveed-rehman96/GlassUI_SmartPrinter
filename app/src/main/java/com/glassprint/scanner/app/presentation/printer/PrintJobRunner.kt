package com.glassprint.scanner.app.presentation.printer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.glassprint.scanner.app.presentation.print.ColorMode
import com.glassprint.scanner.app.presentation.print.PrintSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Health of the selected printer as shown by the status chip. */
enum class PrinterHealth { CHECKING, READY, OFFLINE, NOT_READY }

/**
 * Sends a PDF to an IPP printer: checks the printer, rasterises the chosen pages (grayscale
 * and quality per [PrintSettings]) and posts each page with [IppClient.printImage], once per copy.
 */
object PrintJobRunner {

    sealed class Outcome {
        object Success : Outcome()
        object Unreachable : Outcome()
        object NotReady : Outcome()
        data class Failed(val error: Throwable) : Outcome()
    }

    suspend fun checkHealth(printer: PrinterInfo): PrinterHealth {
        if (!IppClient.isReachable(printer.host, printer.port)) return PrinterHealth.OFFLINE
        // null = printer did not answer the status query; treat as ready and let the job decide.
        val status = IppPrinterStatus.query(printer.host, printer.port)
        return if (status != null && !status.isReady) PrinterHealth.NOT_READY else PrinterHealth.READY
    }

    suspend fun pageCount(file: File): Int = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { it.pageCount }
            }
        }.getOrDefault(0)
    }

    /** First-page thumbnail and page count from a single open of the PDF; (null, 0) if it can't be read. */
    suspend fun thumbnailAndPages(file: File, widthPx: Int): Pair<Bitmap?, Int> = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { r ->
                    val bmp = r.openPage(0).use { page ->
                        val h = (widthPx * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
                        Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                    bmp to r.pageCount
                }
            }
        }.getOrDefault(null to 0)
    }

    suspend fun renderThumbnail(file: File, widthPx: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { r ->
                    r.openPage(0).use { page ->
                        val h = (widthPx * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    }
                }
            }
        }.getOrNull()
    }

    /**
     * @param pageIndexes zero-based pages to print, in order.
     * @param onProgress called before each page is sent: (sentSoFar + 1, totalToSend).
     */
    suspend fun run(
        printer: PrinterInfo,
        file: File,
        settings: PrintSettings,
        pageIndexes: List<Int>,
        onConnecting: () -> Unit,
        onProgress: (current: Int, total: Int) -> Unit
    ): Outcome {
        onConnecting()
        when (checkHealth(printer)) {
            PrinterHealth.OFFLINE -> return Outcome.Unreachable
            PrinterHealth.NOT_READY -> return Outcome.NotReady
            else -> Unit
        }
        val total = pageIndexes.size * settings.copies
        var sent = 0
        return try {
            withContext(Dispatchers.IO) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        repeat(settings.copies) {
                            for (index in pageIndexes) {
                                currentCoroutineContext().ensureActive()
                                withContext(Dispatchers.Main) { onProgress(sent + 1, total) }
                                val pdf = renderPagePdf(renderer, index, settings)
                                IppClient.printImage(printer.host, printer.port, pdf, "application/pdf").getOrThrow()
                                sent++
                            }
                        }
                    }
                }
            }
            Outcome.Success
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Failed(e)
        }
    }

    // Most IPP printers (e.g. HP) don't accept image/jpeg but do accept application/pdf, so the
    // rasterised page (colour mode and quality already applied) is wrapped in a one-page PDF.
    private fun renderPagePdf(renderer: PdfRenderer, index: Int, settings: PrintSettings): ByteArray {
        val bitmap = renderPageBitmap(renderer, index, settings)
        val doc = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = (pageWidth * bitmap.height.toFloat() / bitmap.width).toInt().coerceAtLeast(1)
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create())
            page.canvas.drawBitmap(bitmap, null, android.graphics.Rect(0, 0, pageWidth, pageHeight), null)
            doc.finishPage(page)
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            return out.toByteArray()
        } finally {
            doc.close()
            bitmap.recycle()
        }
    }

    private fun renderPageBitmap(renderer: PdfRenderer, index: Int, settings: PrintSettings): Bitmap {
        val width = settings.quality.rasterWidthPx
        val page = renderer.openPage(index)
        val bitmap: Bitmap
        try {
            val height = (width * page.height.toFloat() / page.width).toInt().coerceAtLeast(1)
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        } finally {
            page.close()
        }
        if (settings.colorMode != ColorMode.BLACK_WHITE) return bitmap
        val gray = toGrayscale(bitmap)
        bitmap.recycle()
        return gray
    }

    private fun toGrayscale(src: Bitmap): Bitmap {
        val gray = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) }) }
        Canvas(gray).drawBitmap(src, 0f, 0f, paint)
        return gray
    }
}
