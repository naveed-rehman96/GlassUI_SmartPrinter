package com.glassprint.scanner.app.presentation.contacts

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream

object ContactsPdfGenerator {

    fun generate(context: Context, contacts: List<Contact>): File {
        val pageW = 595
        val pageH = 842
        val marginH = 40f
        val marginV = 50f
        val itemH = 50f

        val titlePaint = Paint().apply {
            textSize = 20f; isFakeBoldText = true
            color = Color.parseColor("#1976D2"); isAntiAlias = true
        }
        val subtitlePaint = Paint().apply {
            textSize = 11f; color = Color.parseColor("#757575"); isAntiAlias = true
        }
        val namePaint = Paint().apply {
            textSize = 13f; isFakeBoldText = true
            color = Color.parseColor("#1A1A1A"); isAntiAlias = true
        }
        val phonePaint = Paint().apply {
            textSize = 11f; color = Color.parseColor("#757575"); isAntiAlias = true
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#E8E8E8"); strokeWidth = 0.5f
        }
        val circlePaint = Paint().apply {
            color = Color.parseColor("#EFF4FF"); style = Paint.Style.FILL; isAntiAlias = true
        }
        val initialPaint = Paint().apply {
            textSize = 14f; isFakeBoldText = true
            color = Color.parseColor("#1976D2")
            textAlign = Paint.Align.CENTER; isAntiAlias = true
        }

        val document = PdfDocument()
        var pageNum = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        var y = marginV

        // Header
        canvas.drawText("Contacts", marginH, y + 20f, titlePaint)
        canvas.drawText("${contacts.size} selected contact${if (contacts.size != 1) "s" else ""}", marginH, y + 36f, subtitlePaint)
        y += 60f

        for (contact in contacts) {
            if (y + itemH > pageH - marginV) {
                document.finishPage(page)
                pageNum++
                page = document.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                canvas = page.canvas
                y = marginV
            }

            val cx = marginH + 16f
            val cy = y + itemH / 2f
            canvas.drawCircle(cx, cy, 16f, circlePaint)
            val initial = contact.name.firstOrNull()?.uppercase() ?: "?"
            canvas.drawText(initial, cx, cy + 5f, initialPaint)

            canvas.drawText(contact.name, marginH + 40f, cy - 4f, namePaint)
            canvas.drawText(contact.phone, marginH + 40f, cy + 14f, phonePaint)

            y += itemH
            canvas.drawLine(marginH + 38f, y, pageW - marginH, y, dividerPaint)
        }

        document.finishPage(page)

        val file = File(context.cacheDir, "contacts_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }
}
