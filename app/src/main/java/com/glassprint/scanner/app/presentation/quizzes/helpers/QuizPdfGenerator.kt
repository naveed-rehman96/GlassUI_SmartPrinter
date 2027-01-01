package com.glassprint.scanner.app.presentation.quizzes.helpers

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import com.glassprint.scanner.app.R
import com.glassprint.scanner.app.presentation.quizzes.models.QuizQuestion
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

object QuizPdfGenerator {

    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val M = 50f
    private const val CW = PAGE_W - 2 * M

    /** Generates the PDF using pdfBox and returns the saved [File]. Throws on failure. */
    fun generateFile(context: Context, questions: List<QuizQuestion>, includeAnswers: Boolean): File {
        if (!PDFBoxResourceLoader.isReady()) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
        val document = PDDocument()
        var cs = newPage(document)
        var y = PAGE_H - M - 10f

        val bold = PDType1Font.HELVETICA_BOLD
        val regular = PDType1Font.HELVETICA

        cs.writeText(bold, 18f, M, y, if (includeAnswers) "Quiz - Answer Sheet" else "Quiz - Question Sheet")
        y -= 10f
        cs.drawLine(M, y, PAGE_W - M, y)
        y -= 18f

        questions.forEachIndexed { idx, q ->
            val neededHeight = 20f + 16f * (wrapText(q.question, bold, 12f, CW - 20f).size) + 4 * 20f + 20f
            if (y - neededHeight < M + 20f) {
                cs.close()
                cs = newPage(document)
                y = PAGE_H - M - 10f
            }

            cs.writeText(bold, 11f, M, y, "Q${idx + 1}.")
            val catText = q.category.safeAscii()
            val catW = regular.getStringWidth(catText) / 1000f * 9f
            cs.writeText(regular, 9f, PAGE_W - M - catW, y, catText)
            y -= 16f

            wrapText(q.question, bold, 12f, CW - 16f).forEach { line ->
                cs.writeText(bold, 12f, M + 12f, y, line)
                y -= 15f
            }
            y -= 4f

            listOf("A", "B", "C", "D").forEachIndexed { optIdx, label ->
                val optText = q.options.getOrElse(optIdx) { "" }
                val isCorrect = includeAnswers && optIdx == q.correctAnswerIndex
                val cx = M + 18f
                val cy = y - 2f
                val r = 6.5f

                if (isCorrect) {
                    cs.setNonStrokingColor(25, 118, 210)
                    drawCircle(cs, cx, cy, r, filled = true)
                    cs.setNonStrokingColor(255, 255, 255)
                    val lw = bold.getStringWidth(label) / 1000f * 8f
                    cs.writeText(bold, 8f, cx - lw / 2f, cy - 3f, label)
                    cs.setNonStrokingColor(0, 0, 0)
                } else {
                    cs.setStrokingColor(150, 150, 150)
                    cs.setLineWidth(0.6f)
                    drawCircle(cs, cx, cy, r, filled = false)
                    cs.setStrokingColor(0, 0, 0)
                    cs.setNonStrokingColor(100, 100, 100)
                    val lw = regular.getStringWidth(label) / 1000f * 8f
                    cs.writeText(regular, 8f, cx - lw / 2f, cy - 3f, label)
                    cs.setNonStrokingColor(0, 0, 0)
                }

                val optLines = wrapText(optText, if (isCorrect) bold else regular, 10f, CW - 48f)
                optLines.forEachIndexed { lineIdx, line ->
                    cs.writeText(if (isCorrect) bold else regular, 10f, M + 32f, y - lineIdx * 14f, line)
                }
                y -= (optLines.size * 14f).coerceAtLeast(18f)
            }

            y -= 6f
            if (idx < questions.size - 1) {
                cs.setStrokingColor(220, 220, 220)
                cs.setLineWidth(0.3f)
                cs.drawLine(M, y, PAGE_W - M, y)
                cs.setStrokingColor(0, 0, 0)
                y -= 8f
            }
        }

        cs.close()

        val suffix = if (includeAnswers) "answer_sheet" else "question_sheet"
        val file = File(context.cacheDir, "quiz_$suffix.pdf")
        document.save(file)
        document.close()
        return file
    }

    private fun newPage(doc: PDDocument): PDPageContentStream {
        val page = PDPage(PDRectangle(PAGE_W, PAGE_H))
        doc.addPage(page)
        return PDPageContentStream(doc, page)
    }

    private fun PDPageContentStream.writeText(font: PDType1Font, size: Float, x: Float, y: Float, text: String) {
        beginText()
        setFont(font, size)
        newLineAtOffset(x, y)
        showText(text.safeAscii())
        endText()
    }

    private fun PDPageContentStream.drawLine(x1: Float, y1: Float, x2: Float, y2: Float) {
        setLineWidth(0.5f)
        moveTo(x1, y1)
        lineTo(x2, y2)
        stroke()
    }

    private fun drawCircle(cs: PDPageContentStream, cx: Float, cy: Float, r: Float, filled: Boolean) {
        val k = 0.5523f * r
        cs.moveTo(cx + r, cy)
        cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
        cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
        cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
        cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
        if (filled) cs.fill() else cs.stroke()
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
