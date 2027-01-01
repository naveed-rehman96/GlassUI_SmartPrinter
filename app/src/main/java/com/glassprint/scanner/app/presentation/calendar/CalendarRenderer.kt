package com.glassprint.scanner.app.presentation.calendar

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import java.text.DateFormatSymbols
import java.util.Calendar

object CalendarRenderer {

    private val monthNames: Array<String>
        get() = DateFormatSymbols.getInstance().months.copyOfRange(0, 12)

    private val dayNames: Array<String>
        get() {
            val sym = DateFormatSymbols.getInstance().shortWeekdays
            // sym[1]=Sun [2]=Mon [3]=Tue [4]=Wed [5]=Thu [6]=Fri [7]=Sat → reorder to Mon–Sun
            return arrayOf(sym[2], sym[3], sym[4], sym[5], sym[6], sym[7], sym[1])
        }

    private val C_BLUE        = Color.parseColor("#1976D2")
    private val C_BLUE_LIGHT  = Color.parseColor("#E3F2FD")
    private val C_WHITE       = Color.WHITE
    private val C_TEXT        = Color.parseColor("#1A1A1A")
    private val C_SUB         = Color.parseColor("#757575")
    private val C_RED         = Color.parseColor("#E53935")
    private val C_PH1         = Color.parseColor("#81D4FA") // photo placeholder start
    private val C_PH2         = Color.parseColor("#0288D1") // photo placeholder end

    // ─── Public API ──────────────────────────────────────────────────────────

    fun thumbnail(design: CalendarDesign, month: Int, year: Int): Bitmap {
        val w = if (design.isLandscape) 360 else 260
        val h = if (design.isLandscape) 240 else 340
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        renderTo(Canvas(bm), design, month, year, null, w.toFloat(), h.toFloat())
        return bm
    }

    fun previewBitmap(design: CalendarDesign, month: Int, year: Int, photo: Bitmap?, displayW: Int): Bitmap {
        val (pw, ph) = pageSize(design)
        val displayH = (displayW * ph.toFloat() / pw).toInt()
        val bm = Bitmap.createBitmap(displayW, displayH, Bitmap.Config.ARGB_8888)
        renderTo(Canvas(bm), design, month, year, photo, displayW.toFloat(), displayH.toFloat())
        return bm
    }

    fun generatePdf(context: Context, design: CalendarDesign, month: Int, year: Int, photo: Bitmap?): File {
        val (pw, ph) = pageSize(design)
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(pw, ph, 1).create())
        renderTo(page.canvas, design, month, year, photo, pw.toFloat(), ph.toFloat())
        document.finishPage(page)
        val file = File(context.cacheDir, "calendar_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }

    // ─── Routing ─────────────────────────────────────────────────────────────

    private fun renderTo(
        canvas: Canvas, design: CalendarDesign,
        month: Int, year: Int, photo: Bitmap?,
        w: Float, h: Float
    ) {
        canvas.drawColor(C_WHITE)
        when (design) {
            CalendarDesign.CLASSIC    -> drawClassic(canvas, month, year, photo, w, h)
            CalendarDesign.SIDE_RIGHT -> drawSideRight(canvas, month, year, photo, w, h)
            CalendarDesign.SIDE_LEFT  -> drawSideLeft(canvas, month, year, photo, w, h)
            CalendarDesign.FRAMED     -> drawFramed(canvas, month, year, photo, w, h)
            CalendarDesign.MINIMAL    -> drawMinimal(canvas, month, year, photo, w, h)
            CalendarDesign.MODERN     -> drawModern(canvas, month, year, photo, w, h)
        }
    }

    // ─── Layout 1: CLASSIC — photo top, calendar bottom, blue bar ────────────
    private fun drawClassic(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val photoH = h * 0.36f
        val barH   = h * 0.055f
        val calY   = photoH

        drawPhoto(canvas, photo, RectF(0f, 0f, w, photoH))
        canvas.drawRect(0f, h - barH, w, h, solidPaint(C_BLUE))

        val pad = w * 0.05f
        val titleSz = h * 0.038f
        drawMonthYear(canvas, month, year, pad, calY + titleSz * 1.6f, titleSz, C_BLUE)
        drawCalendarGrid(canvas, month, year,
            pad, calY + titleSz * 2.8f,
            w - pad, h - barH - h * 0.01f,
            h * 0.028f)
    }

    // ─── Layout 2: SIDE_RIGHT — calendar left, photo right ───────────────────
    private fun drawSideRight(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val splitX = w * 0.5f
        val pad    = w * 0.04f
        val topPad = h * 0.08f

        canvas.drawRect(0f, 0f, w * 0.012f, h, solidPaint(C_BLUE))
        val titleSz = h * 0.055f
        drawMonthYear(canvas, month, year, pad * 1.5f, topPad + titleSz * 1.4f, titleSz, C_BLUE)
        drawCalendarGrid(canvas, month, year,
            pad * 1.5f, topPad + titleSz * 2.6f,
            splitX - pad, h - h * 0.06f, h * 0.044f)

        drawPhoto(canvas, photo, RectF(splitX, 0f, w, h))
    }

    // ─── Layout 3: SIDE_LEFT — photo left, calendar right ────────────────────
    private fun drawSideLeft(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val splitX = w * 0.5f
        val pad    = w * 0.04f
        val topPad = h * 0.08f

        drawPhoto(canvas, photo, RectF(0f, 0f, splitX, h))
        canvas.drawRect(w - w * 0.012f, 0f, w, h, solidPaint(C_BLUE))

        val titleSz = h * 0.055f
        drawMonthYear(canvas, month, year, splitX + pad, topPad + titleSz * 1.4f, titleSz, C_BLUE)
        drawCalendarGrid(canvas, month, year,
            splitX + pad, topPad + titleSz * 2.6f,
            w - pad * 1.5f, h - h * 0.06f, h * 0.044f)
    }

    // ─── Layout 4: FRAMED — blue header+footer, photo, calendar ─────────────
    private fun drawFramed(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val barH   = h * 0.07f
        val photoH = h * 0.38f
        val pad    = w * 0.05f

        canvas.drawRect(0f, 0f, w, barH, solidPaint(C_BLUE))
        val barTextSz = barH * 0.48f
        val p = textPaint(barTextSz, C_WHITE, bold = true)
        canvas.drawText("${monthNames[month - 1]} $year", pad, barH * 0.72f, p)

        drawPhoto(canvas, photo, RectF(0f, barH, w, barH + photoH))

        val calTop = barH + photoH
        drawCalendarGrid(canvas, month, year,
            pad, calTop + h * 0.02f,
            w - pad, h - barH - h * 0.01f, h * 0.028f)

        canvas.drawRect(0f, h - barH, w, h, solidPaint(C_BLUE))
    }

    // ─── Layout 5: MINIMAL — white bg, small image top-right, large grid ─────
    private fun drawMinimal(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val pad       = w * 0.06f
        val imgSize   = w * 0.28f
        val titleSz   = h * 0.042f
        val calTop    = h * 0.2f

        canvas.drawRect(0f, 0f, w, h * 0.007f, solidPaint(C_BLUE))
        canvas.drawRect(0f, h - h * 0.007f, w, h, solidPaint(C_BLUE))

        drawMonthYear(canvas, month, year, pad, h * 0.13f, titleSz, C_BLUE)

        drawPhoto(canvas, photo, RectF(w - imgSize - pad * 0.5f, pad, w - pad * 0.5f, pad + imgSize * 1.3f))

        canvas.drawRect(pad, calTop - h * 0.008f, w - pad, calTop - h * 0.003f,
            solidPaint(Color.parseColor("#E0E0E0")))

        drawCalendarGrid(canvas, month, year, pad, calTop, w - pad, h - h * 0.04f, h * 0.032f)
    }

    // ─── Layout 6: MODERN — full-bleed image top, calendar on white bottom ───
    private fun drawModern(canvas: Canvas, month: Int, year: Int, photo: Bitmap?, w: Float, h: Float) {
        val splitH  = h * 0.44f
        val pad     = w * 0.05f
        val titleSz = h * 0.04f

        drawPhoto(canvas, photo, RectF(0f, 0f, w, splitH))

        // Dark gradient overlay for text readability
        val overlayPaint = Paint()
        overlayPaint.shader = LinearGradient(
            0f, splitH * 0.55f, 0f, splitH,
            Color.TRANSPARENT, Color.parseColor("#CC000000"),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, splitH * 0.55f, w, splitH, overlayPaint)

        canvas.drawText(
            "${monthNames[month - 1]} $year",
            pad, splitH - titleSz * 1.2f,
            textPaint(titleSz, C_WHITE, bold = true)
        )

        canvas.drawRect(0f, splitH, w, h, solidPaint(C_WHITE))
        drawCalendarGrid(canvas, month, year, pad, splitH + h * 0.03f, w - pad, h - h * 0.02f, h * 0.028f)
    }

    // ─── Calendar grid ────────────────────────────────────────────────────────
    private fun drawCalendarGrid(
        canvas: Canvas, month: Int, year: Int,
        left: Float, top: Float, right: Float, bottom: Float,
        rowH: Float
    ) {
        val colW = (right - left) / 7f

        val hdrPaint  = textPaint(rowH * 0.72f, C_SUB,  align = Paint.Align.CENTER)
        val dayPaint  = textPaint(rowH * 0.78f, C_TEXT, align = Paint.Align.CENTER)
        val sunPaint  = textPaint(rowH * 0.78f, C_RED,  align = Paint.Align.CENTER)

        // Day-name header
        dayNames.forEachIndexed { i, name ->
            val x = left + i * colW + colW / 2f
            canvas.drawText(name, x, top + rowH * 0.78f,
                if (i == 6) sunPaint.copy(C_RED, rowH * 0.72f) else hdrPaint)
        }

        // Calendar data
        val cal = Calendar.getInstance()
        cal.set(year, month - 1, 1)
        // Convert DAY_OF_WEEK (Sun=1) to Mon=0 index
        val firstCol = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
        val maxDay   = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        var day = 1
        for (row in 1..6) {
            if (day > maxDay) break
            for (col in 0..6) {
                if (row == 1 && col < firstCol) continue
                if (day > maxDay) break
                val x = left + col * colW + colW / 2f
                val y = top + row * rowH + rowH * 0.78f
                canvas.drawText(day.toString(), x,  y, if (col == 6) sunPaint else dayPaint)
                day++
            }
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────
    private fun drawMonthYear(canvas: Canvas, month: Int, year: Int, left: Float, baseline: Float, textSz: Float, color: Int) {
        canvas.drawText("${monthNames[month - 1]} $year", left, baseline, textPaint(textSz, color, bold = true))
    }

    private fun drawPhoto(canvas: Canvas, photo: Bitmap?, rect: RectF) {
        if (photo != null) {
            canvas.drawBitmap(photo, null, rect, null)
        } else {
            val p = Paint()
            p.shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                C_PH1, C_PH2, Shader.TileMode.CLAMP
            )
            canvas.drawRect(rect, p)
        }
    }

    private fun solidPaint(color: Int) = Paint().apply { this.color = color }

    private fun textPaint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) = Paint().apply {
        textSize = size
        this.color = color
        isFakeBoldText = bold
        textAlign = align
        isAntiAlias = true
    }

    private fun Paint.copy(color: Int, size: Float) = Paint(this).apply {
        this.color = color; textSize = size
    }

    private fun pageSize(design: CalendarDesign) =
        if (design.isLandscape) 842 to 595 else 595 to 842
}
