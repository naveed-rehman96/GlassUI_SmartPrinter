package com.glassprint.scanner.app.presentation.clipboard

import android.content.Context
import android.graphics.Bitmap
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import java.io.File

object ClipboardPdfGenerator {

    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val M = 50f
    private const val CW = PAGE_W - 2 * M

    fun generateTextPdf(context: Context, text: String): File {
        ensureReady(context)
        val document = PDDocument()
        var cs = newPage(document)
        var y = PAGE_H - M - 10f

        val bold = PDType1Font.HELVETICA_BOLD
        val regular = PDType1Font.HELVETICA

        cs.writeText(bold, 16f, M, y, "Clipboard - Text Content")
        y -= 10f
        cs.drawLine(M, y, PAGE_W - M, y)
        y -= 20f

        // Split on newlines, then word-wrap each paragraph
        for (para in text.split("\n")) {
            val lines = if (para.isBlank()) listOf("") else wrapText(para, regular, 11f, CW)
            for (line in lines) {
                if (y < M + 15f) {
                    cs.close(); cs = newPage(document); y = PAGE_H - M
                }
                if (line.isNotBlank()) cs.writeText(regular, 11f, M, y, line)
                y -= 15f
            }
        }

        cs.close()
        val file = File(context.cacheDir, "clipboard_text.pdf")
        document.save(file)
        document.close()
        return file
    }

    fun generateImagePdf(context: Context, bitmap: Bitmap): File {
        ensureReady(context)

        // pdfBox LosslessFactory requires ARGB_8888
        val src = if (bitmap.config == Bitmap.Config.ARGB_8888) bitmap
                  else bitmap.copy(Bitmap.Config.ARGB_8888, false)

        val document = PDDocument()
        val page = PDPage(PDRectangle(PAGE_W, PAGE_H))
        document.addPage(page)
        val cs = PDPageContentStream(document, page)

        val maxW = CW
        val maxH = PAGE_H - 2 * M
        val scale = minOf(maxW / src.width, maxH / src.height)
        val iw = src.width * scale
        val ih = src.height * scale
        val ix = M + (maxW - iw) / 2f
        val iy = M + (maxH - ih) / 2f

        val pdImage = LosslessFactory.createFromImage(document, src)
        cs.drawImage(pdImage, ix, iy, iw, ih)
        cs.close()

        val file = File(context.cacheDir, "clipboard_image.pdf")
        document.save(file)
        document.close()

        if (src !== bitmap) src.recycle()
        return file
    }

    private fun ensureReady(context: Context) {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(context.applicationContext)
    }

    private fun newPage(doc: PDDocument): PDPageContentStream {
        val page = PDPage(PDRectangle(PAGE_W, PAGE_H))
        doc.addPage(page)
        return PDPageContentStream(doc, page)
    }

    private fun PDPageContentStream.writeText(
        font: PDType1Font, size: Float, x: Float, y: Float, text: String
    ) {
        beginText()
        setFont(font, size)
        newLineAtOffset(x, y)
        showText(text.safeAscii())
        endText()
    }

    private fun PDPageContentStream.drawLine(x1: Float, y1: Float, x2: Float, y2: Float) {
        setLineWidth(0.5f); moveTo(x1, y1); lineTo(x2, y2); stroke()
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
        return lines
    }

    private fun String.safeAscii() = filter { it.code in 32..126 }
}
