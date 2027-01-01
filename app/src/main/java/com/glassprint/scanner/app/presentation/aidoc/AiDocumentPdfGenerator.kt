package com.glassprint.scanner.app.presentation.aidoc

import android.content.Context
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

data class LetterHeader(
    val fromName: String,
    val fromAddress: String,
    val fromPhone: String,
    val date: String,
    val toName: String,
    val toCompany: String,
    val toAddress: String
)

object AiDocumentPdfGenerator {

    private const val MARGIN = 72f          // 1 inch margins on A4
    private const val TITLE_SIZE = 13f
    private const val BODY_SIZE = 11f
    private const val LINE_SPACING = 1.6f

    fun generate(
        context: Context,
        title: String,
        content: String,
        header: LetterHeader? = null
    ): File {
        PDFBoxResourceLoader.init(context)

        val document = PDDocument()
        val pageW = PDRectangle.A4.width
        val pageH = PDRectangle.A4.height
        val contentW = pageW - 2 * MARGIN

        val boldFont = PDType1Font.TIMES_BOLD
        val bodyFont = PDType1Font.TIMES_ROMAN

        val renderLines = mutableListOf<RenderLine>()

        if (header != null) {
            // FROM block
            if (header.fromName.isNotBlank())
                renderLines += RenderLine(header.fromName, bold = true)
            if (header.fromAddress.isNotBlank())
                header.fromAddress.lines().forEach { renderLines += RenderLine(it, bold = false) }
            if (header.fromPhone.isNotBlank())
                renderLines += RenderLine(header.fromPhone, bold = false)
            if (header.date.isNotBlank())
                renderLines += RenderLine(header.date, bold = false)

            renderLines += RenderLine("", bold = false)

            // TO block
            if (header.toName.isNotBlank())
                renderLines += RenderLine(header.toName, bold = false)
            if (header.toCompany.isNotBlank())
                renderLines += RenderLine(header.toCompany, bold = false)
            if (header.toAddress.isNotBlank())
                header.toAddress.lines().forEach { renderLines += RenderLine(it, bold = false) }

            renderLines += RenderLine("", bold = false)
            renderLines += RenderLine("", bold = false)
        } else {
            // Non-letter types: just show the document title
            renderLines += RenderLine(title, bold = true)
            renderLines += RenderLine("", bold = false)
        }

        // AI-generated body — wrap each paragraph to fit content width
        for (para in content.split("\n")) {
            if (para.isBlank()) {
                renderLines += RenderLine("", bold = false)
                continue
            }
            wrapText(para.trim(), bodyFont, contentW).forEach {
                renderLines += RenderLine(it, bold = false)
            }
        }

        // Render pages
        var page = PDPage(PDRectangle.A4)
        document.addPage(page)
        var cs = PDPageContentStream(document, page)
        var yPos = pageH - MARGIN

        for (line in renderLines) {
            val fontSize = if (line.bold) TITLE_SIZE else BODY_SIZE
            val lh = fontSize * LINE_SPACING
            if (yPos - lh < MARGIN) {
                cs.close()
                page = PDPage(PDRectangle.A4)
                document.addPage(page)
                cs = PDPageContentStream(document, page)
                yPos = pageH - MARGIN
            }
            cs.beginText()
            cs.setFont(if (line.bold) boldFont else bodyFont, fontSize)
            cs.newLineAtOffset(MARGIN, yPos)
            if (line.text.isNotEmpty()) cs.showText(sanitize(line.text))
            cs.endText()
            yPos -= lh
        }

        cs.close()
        val out = File(context.cacheDir, "ai_doc_${System.currentTimeMillis()}.pdf")
        document.save(out)
        document.close()
        return out
    }

    private data class RenderLine(val text: String, val bold: Boolean)

    private fun wrapText(text: String, font: PDType1Font, maxWidth: Float): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val test = if (current.isEmpty()) word else "$current $word"
            val testW = try {
                font.getStringWidth(sanitize(test)) / 1000f * BODY_SIZE
            } catch (_: Exception) { 0f }
            if (testW > maxWidth && current.isNotEmpty()) {
                lines += current.toString()
                current = StringBuilder(word)
            } else {
                current = StringBuilder(test)
            }
        }
        if (current.isNotEmpty()) lines += current.toString()
        return lines.ifEmpty { listOf("") }
    }

    private fun sanitize(text: String) = text.map { if (it.code < 256) it else '?' }.joinToString("")
}
