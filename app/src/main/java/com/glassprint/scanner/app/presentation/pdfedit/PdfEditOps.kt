package com.glassprint.scanner.app.presentation.pdfedit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.max
import kotlin.math.min

/**
 * File-to-file PDF operations used by the editor. Every function reads [input] and writes a new
 * file [output], never touching the input, so the session can offer undo by keeping old versions.
 */
object PdfEditOps {

    private fun ensureReady(context: Context) {
        if (!PDFBoxResourceLoader.isReady()) PDFBoxResourceLoader.init(context.applicationContext)
    }

    /** Thrown when the PDF is encrypted and can't be opened for editing. */
    class ProtectedPdfException(cause: Throwable) : Exception(cause)

    private fun load(context: Context, file: File): PDDocument {
        ensureReady(context)
        return try {
            PDDocument.load(file)
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            throw ProtectedPdfException(e)
        }
    }

    // ---- page structure ---------------------------------------------------------------------

    /** Writes the pages of [input] in the given [order] (duplicates allowed; omitted pages are dropped). */
    fun rebuild(context: Context, input: File, output: File, order: List<Int>) {
        val src = load(context, input)
        val dst = PDDocument()
        try {
            order.forEach { dst.importPage(src.getPage(it)) }
            dst.save(output)
        } finally {
            dst.close(); src.close() // the source must stay open until the destination is saved
        }
    }

    fun rotatePage(context: Context, input: File, output: File, index: Int, degrees: Int) {
        load(context, input).use { doc ->
            val page = doc.getPage(index)
            page.rotation = ((page.rotation + degrees) % 360 + 360) % 360
            doc.save(output)
        }
    }

    fun addBlankPage(context: Context, input: File, output: File, afterIndex: Int?) {
        load(context, input).use { doc ->
            val ref = doc.getPage(afterIndex ?: (doc.numberOfPages - 1))
            val box = ref.cropBox
            val rotated = ref.rotation % 180 != 0
            val size = if (rotated) PDRectangle(box.height, box.width) else PDRectangle(box.width, box.height)
            insert(doc, PDPage(size), afterIndex)
            doc.save(output)
        }
    }

    fun addImagePage(context: Context, input: File, output: File, afterIndex: Int?, image: Bitmap) {
        load(context, input).use { doc ->
            val page = PDPage(PDRectangle.A4)
            insert(doc, page, afterIndex)
            val argb = if (image.config == Bitmap.Config.ARGB_8888) image else image.copy(Bitmap.Config.ARGB_8888, false)
            val pdImage = LosslessFactory.createFromImage(doc, argb)
            val margin = 24f
            val maxW = PDRectangle.A4.width - 2 * margin
            val maxH = PDRectangle.A4.height - 2 * margin
            val scale = min(maxW / argb.width, maxH / argb.height)
            val w = argb.width * scale
            val h = argb.height * scale
            PDPageContentStream(doc, page).use {
                it.drawImage(pdImage, margin + (maxW - w) / 2f, margin + (maxH - h) / 2f, w, h)
            }
            if (argb !== image) argb.recycle()
            doc.save(output)
        }
    }

    private fun insert(doc: PDDocument, page: PDPage, afterIndex: Int?) {
        if (afterIndex == null || doc.numberOfPages == 0) doc.addPage(page)
        else doc.pages.insertAfter(page, doc.getPage(afterIndex))
    }

    /** Appends every PDF in [others] to the end of [input]. */
    fun append(context: Context, input: File, output: File, others: List<File>) {
        ensureReady(context)
        val merger = PDFMergerUtility()
        merger.addSource(input)
        others.forEach { merger.addSource(it) }
        merger.destinationFileName = output.absolutePath
        try {
            merger.mergeDocuments(null)
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            throw ProtectedPdfException(e)
        }
    }

    fun pageCount(context: Context, file: File): Int = load(context, file).use { it.numberOfPages }

    // ---- text -------------------------------------------------------------------------------

    /** Text of every page (index = page), empty strings for pages without a text layer. */
    fun extractText(context: Context, file: File): List<String> {
        val doc = load(context, file)
        try {
            val stripper = PDFTextStripper()
            return (1..doc.numberOfPages).map { n ->
                stripper.startPage = n
                stripper.endPage = n
                stripper.getText(doc).trim()
            }
        } finally {
            doc.close()
        }
    }

    // ---- annotations ------------------------------------------------------------------------

    /** Maps display coordinates (normalized, top-left origin) to PDF user space, honoring page rotation / crop box. */
    private class PageMapper(page: PDPage) {
        private val box = page.cropBox
        val rotation = ((page.rotation % 360) + 360) % 360
        private val w = box.width
        private val h = box.height
        /** Size of the page as displayed, in points. */
        val visualW = if (rotation % 180 == 0) w else h
        val visualH = if (rotation % 180 == 0) h else w

        fun map(nx: Float, ny: Float): PointF {
            val vx = nx * visualW
            val vy = ny * visualH
            val (x, y) = when (rotation) {
                90 -> vy to vx
                180 -> (w - vx) to vy
                270 -> (w - vy) to (h - vx)
                else -> vx to (h - vy)
            }
            return PointF(box.lowerLeftX + x, box.lowerLeftY + y)
        }
    }

    private fun rgb(color: Int) = Triple(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)

    /** Characters the built-in Helvetica font can encode (WinAnsi / Latin-1). */
    fun isSupportedText(text: String) = text.all { it == '\n' || it.code in 32..126 || it.code in 160..255 }

    fun applyAnnotations(context: Context, input: File, output: File, byPage: Map<Int, List<PdfAnnotation>>) {
        load(context, input).use { doc ->
            for ((index, list) in byPage) {
                if (index !in 0 until doc.numberOfPages || list.isEmpty()) continue
                val page = doc.getPage(index)
                val mapper = PageMapper(page)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    list.forEach { drawAnnotation(doc, cs, mapper, it) }
                }
            }
            doc.save(output)
        }
    }

    // ---- watermark --------------------------------------------------------------------------

    /**
     * [family] 0 Helvetica / 1 Times / 2 Courier, [style] 0 regular / 1 bold / 2 italic, [sizeNorm] is a fraction of
     * the page width, [rotationDeg] turns the text counter-clockwise on the displayed page, [position] is 0..8
     * (row * 3 + column, top-left first).
     */
    class WatermarkSpec(
        val text: String, val family: Int, val style: Int, val sizeNorm: Float,
        val opacity: Float, val rotationDeg: Float, val color: Int, val position: Int
    )

    private fun watermarkFont(family: Int, style: Int): PDType1Font = when (family) {
        1 -> when (style) { 1 -> PDType1Font.TIMES_BOLD; 2 -> PDType1Font.TIMES_ITALIC; else -> PDType1Font.TIMES_ROMAN }
        2 -> when (style) { 1 -> PDType1Font.COURIER_BOLD; 2 -> PDType1Font.COURIER_OBLIQUE; else -> PDType1Font.COURIER }
        else -> when (style) { 1 -> PDType1Font.HELVETICA_BOLD; 2 -> PDType1Font.HELVETICA_OBLIQUE; else -> PDType1Font.HELVETICA }
    }

    /** Stamps [spec] on every page, sized and placed per page so mixed page sizes and rotated pages come out right. */
    fun addWatermark(context: Context, input: File, output: File, spec: WatermarkSpec) {
        val text = spec.text.map { if (it.code in 32..126 || it.code in 160..255) it else '?' }.joinToString("")
        load(context, input).use { doc ->
            val font = watermarkFont(spec.family, spec.style)
            val alpha = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = spec.opacity }
            val (r, g, b) = rgb(spec.color)
            val rad = Math.toRadians(spec.rotationDeg.toDouble())
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            for (page in doc.pages) {
                val m = PageMapper(page)
                val size = spec.sizeNorm * m.visualW
                val tw = font.getStringWidth(text) / 1000f * size
                val bw = tw * abs(c) + size * abs(s) // rotated bounding box
                val bh = tw * abs(s) + size * abs(c)
                val margin = m.visualW * 0.05f
                fun place(index: Int, extent: Float, total: Float) = when {
                    extent + 2 * margin > total || index == 1 -> total / 2f
                    index == 0 -> margin + extent / 2f
                    else -> total - margin - extent / 2f
                }
                val cx = place(spec.position % 3, bw, m.visualW)
                val cyDown = place(spec.position / 3, bh, m.visualH)
                val cyUp = m.visualH - cyDown
                // Text starts at its baseline origin; shift back from the box centre by half the width and ~30% of the height.
                val ox = cx - (tw / 2f * c - size * 0.3f * s)
                val oyUp = cyUp - (tw / 2f * s + size * 0.3f * c)
                val p = m.map(ox / m.visualW, (m.visualH - oyUp) / m.visualH)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(alpha)
                    cs.setNonStrokingColor(r, g, b)
                    cs.beginText()
                    cs.setFont(font, size)
                    cs.setTextMatrix(Matrix.getRotateInstance(rad + m.rotation * PI / 180.0, p.x, p.y))
                    cs.showText(text)
                    cs.endText()
                    cs.restoreGraphicsState()
                }
            }
            doc.save(output)
        }
    }

    private fun drawAnnotation(doc: PDDocument, cs: PDPageContentStream, m: PageMapper, a: PdfAnnotation) {
        when (a) {
            is PdfAnnotation.Ink -> {
                if (a.points.size < 2) return
                val (r, g, b) = rgb(a.color)
                cs.setStrokingColor(r, g, b)
                cs.setLineWidth(max(a.widthNorm * m.visualW, 0.5f))
                cs.setLineCapStyle(1)
                cs.setLineJoinStyle(1)
                val first = m.map(a.points[0].x, a.points[0].y)
                cs.moveTo(first.x, first.y)
                for (i in 1 until a.points.size) {
                    val p = m.map(a.points[i].x, a.points[i].y)
                    cs.lineTo(p.x, p.y)
                }
                cs.stroke()
            }
            is PdfAnnotation.Marker -> {
                val (r, g, b) = rgb(a.color)
                val tl = m.map(a.rect.left, a.rect.top)
                val tr = m.map(a.rect.right, a.rect.top)
                val br = m.map(a.rect.right, a.rect.bottom)
                val bl = m.map(a.rect.left, a.rect.bottom)
                when (a.kind) {
                    PdfAnnotation.Marker.Kind.HIGHLIGHT -> {
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.35f })
                        cs.setNonStrokingColor(r, g, b)
                        cs.moveTo(tl.x, tl.y); cs.lineTo(tr.x, tr.y); cs.lineTo(br.x, br.y); cs.lineTo(bl.x, bl.y)
                        cs.closePath()
                        cs.fill()
                        cs.restoreGraphicsState()
                    }
                    else -> {
                        val underline = a.kind == PdfAnnotation.Marker.Kind.UNDERLINE
                        val y = if (underline) a.rect.bottom else (a.rect.top + a.rect.bottom) / 2f
                        val p1 = m.map(a.rect.left, y)
                        val p2 = m.map(a.rect.right, y)
                        cs.setStrokingColor(r, g, b)
                        cs.setLineWidth(max(m.visualW * 0.0026f, 0.8f))
                        cs.moveTo(p1.x, p1.y); cs.lineTo(p2.x, p2.y)
                        cs.stroke()
                    }
                }
            }
            is PdfAnnotation.Text -> {
                val (r, g, b) = rgb(a.color)
                val size = a.sizeNorm * m.visualW
                val theta = m.rotation * PI / 180.0
                cs.setNonStrokingColor(r, g, b)
                a.text.split('\n').forEachIndexed { i, raw ->
                    val line = raw.map { if (it.code in 32..126 || it.code in 160..255) it else '?' }.joinToString("")
                    // baseline of line i, in display space (points) -> normalized for the mapper
                    val baselineY = a.y * m.visualH + size * (0.85f + 1.2f * i)
                    val p = m.map(a.x, baselineY / m.visualH)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, size)
                    cs.setTextMatrix(Matrix.getRotateInstance(theta, p.x, p.y))
                    cs.showText(line)
                    cs.endText()
                }
            }
            is PdfAnnotation.Signature -> {
                val argb = if (a.bitmap.config == Bitmap.Config.ARGB_8888) a.bitmap else a.bitmap.copy(Bitmap.Config.ARGB_8888, false)
                val image = LosslessFactory.createFromImage(doc, argb)
                val wPts = a.widthNorm * m.visualW
                val hPts = wPts * a.bitmap.height / a.bitmap.width
                val hNorm = hPts / m.visualH
                val origin = m.map(a.x, a.y + hNorm) // bottom-left corner of the image as displayed
                val theta = m.rotation * PI / 180.0
                val c = Math.cos(theta).toFloat()
                val s = Math.sin(theta).toFloat()
                cs.drawImage(image, Matrix(wPts * c, wPts * s, -hPts * s, hPts * c, origin.x, origin.y))
                if (argb !== a.bitmap) argb.recycle()
            }
        }
    }
}
