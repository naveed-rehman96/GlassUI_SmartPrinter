package com.glassprint.scanner.app.presentation.notes

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil

object NotesPdfGenerator {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN_H = 50
    private const val MARGIN_V = 60
    private val CONTENT_W = PAGE_W - 2 * MARGIN_H
    private val CONTENT_H = PAGE_H - 2 * MARGIN_V

    fun generate(context: Context, title: String, body: Spanned): File {
        val pdfDoc = PdfDocument()

        val titleText = title.ifBlank { "Untitled Note" }

        // TextPaint.density defaults to 1.0f so AbsoluteSizeSpan(N, dip=true) → N pt on PDF canvas
        val titlePaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 20f
            color = Color.BLACK
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val titleLayout = StaticLayout.Builder
            .obtain(titleText, 0, titleText.length, titlePaint, CONTENT_W)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.2f)
            .build()

        val sepGap = 18f
        val headerH = titleLayout.height.toFloat() + sepGap

        val bodyPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = 14f
            color = Color.BLACK
        }

        val safeBody: Spanned = if (body.isEmpty()) SpannableString(" ") else body

        val bodyLayout = StaticLayout.Builder
            .obtain(safeBody, 0, safeBody.length, bodyPaint, CONTENT_W)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.25f)
            .build()

        val totalH = headerH + bodyLayout.height.toFloat()
        val pagesNeeded = ceil(totalH / CONTENT_H).toInt().coerceAtLeast(1)

        val linePaint = Paint().apply {
            color = Color.LTGRAY
            strokeWidth = 1f
            isAntiAlias = true
        }

        for (pageIdx in 0 until pagesNeeded) {
            val pageInfo = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageIdx + 1).create()
            val page = pdfDoc.startPage(pageInfo)
            val canvas = page.canvas

            canvas.drawColor(Color.WHITE)

            val pageOffsetY = pageIdx.toFloat() * CONTENT_H

            canvas.save()
            canvas.clipRect(
                MARGIN_H.toFloat(),
                MARGIN_V.toFloat(),
                (PAGE_W - MARGIN_H).toFloat(),
                (PAGE_H - MARGIN_V).toFloat()
            )
            canvas.translate(MARGIN_H.toFloat(), MARGIN_V.toFloat() - pageOffsetY)

            // Title (only fully visible on first page's clip region)
            titleLayout.draw(canvas)

            // Separator line
            canvas.drawLine(0f, titleLayout.height + 6f, CONTENT_W.toFloat(), titleLayout.height + 6f, linePaint)

            // Body content
            canvas.save()
            canvas.translate(0f, headerH)
            bodyLayout.draw(canvas)
            canvas.restore()

            canvas.restore()

            pdfDoc.finishPage(page)
        }

        val file = File(context.cacheDir, "note_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { pdfDoc.writeTo(it) }
        pdfDoc.close()

        return file
    }
}
