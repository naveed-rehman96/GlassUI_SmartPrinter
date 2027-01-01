package com.glassprint.scanner.app.presentation.tools.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object PdfToolsHelper {

    private fun ensureReady(context: Context) {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(context.applicationContext)
    }

    fun getOutputDir(context: Context): File {
        val dir = File(context.filesDir, "pdf_tools_output")
        dir.mkdirs()
        return dir
    }

    fun renderPageThumbnail(file: File, pageIndex: Int, widthPx: Int): Bitmap? {
        return try {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            if (pageIndex >= renderer.pageCount) {
                renderer.close(); fd.close(); return null
            }
            val page = renderer.openPage(pageIndex)
            val height = (page.height.toFloat() / page.width * widthPx).toInt()
            val bmp = Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            renderer.close()
            fd.close()
            bmp
        } catch (e: Exception) {
            null
        }
    }

    fun getPageCount(file: File): Int {
        return try {
            val fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(fd)
            val count = renderer.pageCount
            renderer.close()
            fd.close()
            count
        } catch (e: Exception) {
            0
        }
    }

    fun addPageNumbers(
        context: Context,
        inputFile: File,
        outputName: String,
        fontSize: Float = 30f,
        fontType: Int = 0,
        fontStyle: Int = 0,
        alignment: Int = 4,
        verticalAdj: Float = 0f,
        horizontalAdj: Float = 0f,
        textFormat: Int = 0,
        overrideX: Float? = null,
        overrideY: Float? = null
    ): File {
        require(fontSize > 0f) { "Font size must be greater than 0" }
        ensureReady(context)
        val outputFile = File(getOutputDir(context), outputName)
        val hAlign = alignment % 3   // 0=Left, 1=Center, 2=Right
        val vAlign = alignment / 3   // 0=Top,  1=Bottom

        PDDocument.load(inputFile).use { doc ->
            val font = resolveFont(fontType, fontStyle)
            val totalPages = doc.numberOfPages
            doc.pages.forEachIndexed { index, page ->
                val pageWidth  = page.mediaBox.width
                val pageHeight = page.mediaBox.height
                val pageText = if (textFormat == 1) "${index + 1} / $totalPages" else "${index + 1}"
                val textWidth = try {
                    font.getStringWidth(pageText.safeAscii()) / 1000f * fontSize
                } catch (e: Exception) { pageText.length * fontSize * 0.5f }

                val x = overrideX ?: when (hAlign) {
                    0    -> 50f + horizontalAdj
                    2    -> pageWidth - textWidth - 50f + horizontalAdj
                    else -> (pageWidth - textWidth) / 2f + horizontalAdj
                }
                val y = overrideY ?: when (vAlign) {
                    0    -> pageHeight - 30f + verticalAdj  // Top: 30pt from top edge
                    else -> 30f + verticalAdj               // Bottom: 30pt from bottom edge
                }

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { stream ->
                    stream.beginText()
                    stream.setFont(font, fontSize)
                    stream.setNonStrokingColor(0f, 0f, 0f)
                    stream.newLineAtOffset(x, y)
                    stream.showText(pageText.safeAscii())
                    stream.endText()
                }
            }
            doc.save(outputFile)
        }
        return outputFile
    }
    fun mergePdfs(context: Context, files: List<File>, outputName: String): File {
        ensureReady(context)
        val out = File(getOutputDir(context), outputName)
        val merger = PDFMergerUtility()
        for (f in files) merger.addSource(f)
        merger.destinationFileName = out.absolutePath
        merger.mergeDocuments(null)
        return out
    }

    fun deletePages(context: Context, inputFile: File, pagesToDelete: Set<Int>, outputName: String): File {
        ensureReady(context)
        val doc = PDDocument.load(inputFile)
        val sorted = pagesToDelete.sortedDescending()
        for (idx in sorted) {
            if (idx < doc.numberOfPages) doc.removePage(idx)
        }
        val out = File(getOutputDir(context), outputName)
        doc.save(out)
        doc.close()
        return out
    }

    fun reorderPages(context: Context, inputFile: File, newOrder: List<Int>, outputName: String): File {
        ensureReady(context)
        val source = PDDocument.load(inputFile)
        val newDoc = PDDocument()
        val pages = source.pages.toList()
        for (idx in newOrder) {
            if (idx < pages.size) newDoc.addPage(pages[idx])
        }
        val out = File(getOutputDir(context), outputName)
        newDoc.save(out)
        newDoc.close()
        source.close()
        return out
    }

    fun passwordProtect(context: Context, inputFile: File, userPwd: String, outputName: String): File {
        ensureReady(context)
        val doc = PDDocument.load(inputFile)
        val ap = AccessPermission()
        val spp = StandardProtectionPolicy("owner_${System.currentTimeMillis()}", userPwd, ap)
        spp.encryptionKeyLength = 128
        doc.protect(spp)
        val out = File(getOutputDir(context), outputName)
        doc.save(out)
        doc.close()
        return out
    }

    fun imagesToPdf(
        context: Context,
        bitmaps: List<Bitmap>,
        outputName: String,
        onProgress: ((current: Int, total: Int) -> Unit)? = null
    ): File {
        ensureReady(context)
        val doc = PDDocument()
        for ((index, bmp) in bitmaps.withIndex()) {
            onProgress?.invoke(index + 1, bitmaps.size)
            val argb = if (bmp.config == Bitmap.Config.ARGB_8888) bmp else bmp.copy(Bitmap.Config.ARGB_8888, false)
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val pdImg = LosslessFactory.createFromImage(doc, argb)
            val pw = PDRectangle.A4.width
            val ph = PDRectangle.A4.height
            val margin = 30f
            val maxW = pw - 2 * margin
            val maxH = ph - 2 * margin
            val scale = min(maxW / argb.width, maxH / argb.height)
            val iw = argb.width * scale
            val ih = argb.height * scale
            val ix = margin + (maxW - iw) / 2f
            val iy = margin + (maxH - ih) / 2f
            val cs = PDPageContentStream(doc, page)
            cs.drawImage(pdImg, ix, iy, iw, ih)
            cs.close()
            if (argb !== bmp) argb.recycle()
        }
        val out = File(getOutputDir(context), outputName)
        doc.save(out)
        doc.close()
        return out
    }

    fun textToPdf(context: Context, text: String, outputName: String): File {
        ensureReady(context)
        val doc = PDDocument()
        val pageW = 595f
        val pageH = 842f
        val margin = 50f
        val contentW = pageW - 2 * margin
        val font = PDType1Font.HELVETICA
        val fontSize = 12f
        var cs = newPage(doc, pageW, pageH)
        var y = pageH - margin - fontSize

        cs.beginText()
        cs.setFont(font, fontSize)
        cs.setNonStrokingColor(0f, 0f, 0f)
        cs.newLineAtOffset(margin, y)

        for (para in text.split("\n")) {
            val lines = wrapText(para.ifBlank { " " }, font, fontSize, contentW)
            for (line in lines) {
                if (y < margin + fontSize) {
                    cs.endText()
                    cs.close()
                    cs = newPage(doc, pageW, pageH)
                    y = pageH - margin - fontSize
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.setNonStrokingColor(0f, 0f, 0f)
                    cs.newLineAtOffset(margin, y)
                }
                cs.showText(line.safeAscii())
                cs.newLineAtOffset(0f, -(fontSize + 4f))
                y -= (fontSize + 4f)
            }
        }
        cs.endText()
        cs.close()
        val out = File(getOutputDir(context), outputName)
        doc.save(out)
        doc.close()
        return out
    }

    private fun newPage(doc: PDDocument, w: Float, h: Float): PDPageContentStream {
        val page = PDPage(PDRectangle(w, h))
        doc.addPage(page)
        return PDPageContentStream(doc, page)
    }

    private fun resolveFont(fontType: Int, fontStyle: Int): PDType1Font = when {
        fontType == 1 && fontStyle == 1 -> PDType1Font.TIMES_BOLD
        fontType == 1 && fontStyle == 2 -> PDType1Font.TIMES_ITALIC
        fontType == 1 -> PDType1Font.TIMES_ROMAN
        fontType == 2 && fontStyle == 1 -> PDType1Font.COURIER_BOLD
        fontType == 2 && fontStyle == 2 -> PDType1Font.COURIER_OBLIQUE
        fontType == 2 -> PDType1Font.COURIER
        fontStyle == 1 -> PDType1Font.HELVETICA_BOLD
        fontStyle == 2 -> PDType1Font.HELVETICA_OBLIQUE
        else -> PDType1Font.HELVETICA
    }

    private fun wrapText(text: String, font: PDType1Font, size: Float, maxW: Float): List<String> {
        val words = text.safeAscii().split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val test = if (current.isEmpty()) word else "$current $word"
            val w = try { font.getStringWidth(test) / 1000f * size } catch (e: Exception) { test.length * size * 0.55f }
            if (w > maxW && current.isNotEmpty()) { lines.add(current); current = word }
            else current = test
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines.ifEmpty { listOf("") }
    }

    private fun String.safeAscii() = filter { it.code in 32..126 }
}
