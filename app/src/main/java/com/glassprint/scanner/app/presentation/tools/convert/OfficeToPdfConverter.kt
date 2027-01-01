package com.glassprint.scanner.app.presentation.tools.convert

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Xml
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.util.zip.ZipInputStream
import kotlin.math.min

object OfficeToPdfConverter {

    private const val PAGE_W = 595f
    private const val PAGE_H = 842f
    private const val MARGIN = 45f
    private const val CONTENT_W = PAGE_W - 2 * MARGIN

    private fun ensurePdfBox(context: Context) {
        if (!PDFBoxResourceLoader.isReady()) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    data class DocParagraph(
        val text: String,
        val isHeading: Boolean = false,
        val isBold: Boolean = false
    )

    data class SlideData(
        val index: Int,
        val lines: List<String>,
        val images: List<Bitmap>
    )

    // =========================================================================
    // 1. WORD (.docx / .txt / .doc) -> PDF
    // =========================================================================
    fun convertWordToPdf(context: Context, inputFile: File, outputName: String): File {
        ensurePdfBox(context)
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".pdf"))

        val paragraphs = mutableListOf<DocParagraph>()
        val mediaImages = mutableListOf<Bitmap>()

        val isZip = isZipFile(inputFile)
        if (isZip) {
            val zipEntries = readZipEntries(inputFile)
            val docXml = zipEntries["word/document.xml"]
            if (docXml != null) {
                paragraphs.addAll(parseDocxXml(docXml))
            }
            // Extract embedded images in word/media/
            zipEntries.keys
                .filter { it.startsWith("word/media/") }
                .sorted()
                .forEach { key ->
                    zipEntries[key]?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
                            mediaImages.add(bmp)
                        }
                    }
                }
        }

        if (paragraphs.isEmpty()) {
            // Fallback for plain text (.txt) or legacy .doc readable strings
            val rawText = extractReadableTextFallback(inputFile)
            rawText.split("\n").forEach { line ->
                paragraphs.add(DocParagraph(line.trimEnd()))
            }
        }

        if (paragraphs.isEmpty() && mediaImages.isEmpty()) {
            paragraphs.add(DocParagraph("(Empty Document)"))
        }

        val doc = PDDocument()
        var page = PDPage(PDRectangle(PAGE_W, PAGE_H))
        doc.addPage(page)
        var cs = PDPageContentStream(doc, page)
        var y = PAGE_H - MARGIN

        for (para in paragraphs) {
            if (para.text.isBlank()) {
                y -= 10f
                if (y < MARGIN + 20f) {
                    cs.close()
                    page = PDPage(PDRectangle(PAGE_W, PAGE_H))
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    y = PAGE_H - MARGIN
                }
                continue
            }

            val font = when {
                para.isHeading -> PDType1Font.HELVETICA_BOLD
                para.isBold -> PDType1Font.HELVETICA_BOLD
                else -> PDType1Font.HELVETICA
            }
            val fontSize = if (para.isHeading) 15f else 11f
            val lineHeight = if (para.isHeading) 20f else 15f

            val wrappedLines = wrapText(para.text, font, fontSize, CONTENT_W)
            for (line in wrappedLines) {
                if (y < MARGIN + lineHeight) {
                    cs.close()
                    page = PDPage(PDRectangle(PAGE_W, PAGE_H))
                    doc.addPage(page)
                    cs = PDPageContentStream(doc, page)
                    y = PAGE_H - MARGIN
                }
                cs.writeSafeText(font, fontSize, MARGIN, y, line)
                y -= lineHeight
            }
            y -= 4f
        }

        // Draw any embedded images from word/media/
        for (bmp in mediaImages) {
            val src = ensureArgb(bmp)
            val maxW = CONTENT_W
            val maxH = 260f
            val scale = min(maxW / src.width, maxH / src.height).coerceAtMost(1f)
            val drawW = src.width * scale
            val drawH = src.height * scale

            if (y - drawH < MARGIN) {
                cs.close()
                page = PDPage(PDRectangle(PAGE_W, PAGE_H))
                doc.addPage(page)
                cs = PDPageContentStream(doc, page)
                y = PAGE_H - MARGIN
            }
            val pdImg = LosslessFactory.createFromImage(doc, src)
            cs.drawImage(pdImg, MARGIN, y - drawH, drawW, drawH)
            y -= (drawH + 16f)
            if (src !== bmp) src.recycle()
            bmp.recycle()
        }

        cs.close()
        doc.save(outFile)
        doc.close()
        return outFile
    }

    // =========================================================================
    // 2. EXCEL (.xlsx / .csv) -> PDF
    // =========================================================================
    fun convertExcelToPdf(context: Context, inputFile: File, outputName: String): File {
        ensurePdfBox(context)
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".pdf"))

        val rows: List<List<String>> = if (isZipFile(inputFile)) {
            parseXlsxRows(inputFile)
        } else {
            parseCsvRows(inputFile)
        }

        val tableRows = rows.ifEmpty { listOf(listOf("(Empty Spreadsheet)")) }

        val doc = PDDocument()
        var page = PDPage(PDRectangle(PAGE_W, PAGE_H))
        doc.addPage(page)
        var cs = PDPageContentStream(doc, page)
        var y = PAGE_H - MARGIN

        // Title header
        cs.writeSafeText(
            PDType1Font.HELVETICA_BOLD,
            13f,
            MARGIN,
            y,
            inputFile.nameWithoutExtension.take(50)
        )
        y -= 20f

        val maxCols = tableRows.maxOfOrNull { it.size }?.coerceIn(1, 8) ?: 1
        val colW = CONTENT_W / maxCols
        val rowH = 20f

        tableRows.forEachIndexed { rowIndex, row ->
            if (y - rowH < MARGIN) {
                cs.close()
                page = PDPage(PDRectangle(PAGE_W, PAGE_H))
                doc.addPage(page)
                cs = PDPageContentStream(doc, page)
                y = PAGE_H - MARGIN
            }

            val isHeader = rowIndex == 0
            if (isHeader) {
                cs.setNonStrokingColor(233, 242, 255)
                cs.addRect(MARGIN, y - rowH, CONTENT_W, rowH)
                cs.fill()
                cs.setNonStrokingColor(0, 0, 0)
            }

            // Draw cell borders and cell text
            for (c in 0 until maxCols) {
                val cellX = MARGIN + c * colW
                cs.setStrokingColor(210, 215, 225)
                cs.setLineWidth(0.6f)
                cs.addRect(cellX, y - rowH, colW, rowH)
                cs.stroke()

                val cellText = row.getOrNull(c)?.trim().orEmpty()
                if (cellText.isNotEmpty()) {
                    val font = if (isHeader) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                    val clipped = clipTextToWidth(cellText, font, 9.5f, colW - 8f)
                    cs.setNonStrokingColor(26, 26, 26)
                    cs.writeSafeText(font, 9.5f, cellX + 4f, y - 14f, clipped)
                }
            }
            y -= rowH
        }

        cs.close()
        doc.save(outFile)
        doc.close()
        return outFile
    }

    // =========================================================================
    // 3. POWERPOINT (.pptx) -> PDF
    // =========================================================================
    fun convertPptToPdf(context: Context, inputFile: File, outputName: String): File {
        ensurePdfBox(context)
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".pdf"))

        val slides = if (isZipFile(inputFile)) {
            parsePptxSlides(inputFile)
        } else {
            val fallbackLines = extractReadableTextFallback(inputFile)
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            listOf(SlideData(1, fallbackLines.ifEmpty { listOf("(Presentation Slide)") }, emptyList()))
        }

        val slideList = slides.ifEmpty {
            listOf(SlideData(1, listOf("(Empty Presentation)"), emptyList()))
        }

        // Landscape slide dimensions (842 x 595 pt)
        val slideW = 842f
        val slideH = 595f
        val slideMargin = 48f
        val usableW = slideW - 2 * slideMargin

        val doc = PDDocument()

        for (slide in slideList) {
            val page = PDPage(PDRectangle(slideW, slideH))
            doc.addPage(page)
            val cs = PDPageContentStream(doc, page)

            // Subtle slide border
            cs.setStrokingColor(220, 226, 236)
            cs.setLineWidth(1f)
            cs.addRect(20f, 20f, slideW - 40f, slideH - 40f)
            cs.stroke()

            // Top accent bar
            cs.setNonStrokingColor(0, 102, 255)
            cs.addRect(20f, slideH - 28f, slideW - 40f, 8f)
            cs.fill()
            cs.setNonStrokingColor(26, 26, 26)

            var y = slideH - 70f

            slide.lines.forEachIndexed { idx, text ->
                val isTitle = idx == 0
                val font = if (isTitle) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA
                val size = if (isTitle) 22f else 14f
                val lineH = if (isTitle) 28f else 20f
                val prefix = if (isTitle) "" else "• "

                val wrapped = wrapText(prefix + text, font, size, usableW)
                for (wLine in wrapped) {
                    if (y > 60f) {
                        cs.writeSafeText(font, size, slideMargin, y, wLine)
                        y -= lineH
                    }
                }
                y -= if (isTitle) 14f else 6f
            }

            // Draw first image on slide if present
            slide.images.firstOrNull()?.let { bmp ->
                val src = ensureArgb(bmp)
                val availH = (y - 55f).coerceAtLeast(120f)
                val maxW = usableW * 0.75f
                val scale = min(maxW / src.width, availH / src.height).coerceAtMost(1f)
                val iw = src.width * scale
                val ih = src.height * scale
                val ix = slideMargin + (usableW - iw) / 2f
                val iy = 45f
                val pdImg = LosslessFactory.createFromImage(doc, src)
                cs.drawImage(pdImg, ix, iy, iw, ih)
                if (src !== bmp) src.recycle()
            }
            slide.images.forEach { it.recycle() }

            // Slide number footer
            cs.setNonStrokingColor(130, 138, 150)
            cs.writeSafeText(
                PDType1Font.HELVETICA,
                10f,
                slideW - 95f,
                32f,
                "Slide ${slide.index}"
            )

            cs.close()
        }

        doc.save(outFile)
        doc.close()
        return outFile
    }

    // =========================================================================
    // XML & ZIP Helpers
    // =========================================================================
    private fun parseDocxXml(xmlBytes: ByteArray): List<DocParagraph> {
        val result = mutableListOf<DocParagraph>()
        try {
            val parser = Xml.newPullParser()
            parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
            var event = parser.eventType
            var currentText = StringBuilder()
            var isHeading = false
            var isBold = false
            var inParagraph = false

            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name) {
                            "p" -> {
                                inParagraph = true
                                currentText = StringBuilder()
                                isHeading = false
                                isBold = false
                            }
                            "pStyle" -> {
                                val styleVal = parser.getAttributeValue(null, "val")
                                    ?: parser.getAttributeValue(0)
                                    ?: ""
                                if (styleVal.contains("Heading", ignoreCase = true) ||
                                    styleVal.contains("Title", ignoreCase = true)
                                ) {
                                    isHeading = true
                                }
                            }
                            "b" -> isBold = true
                            "t" -> {
                                val txt = parser.nextText()
                                if (inParagraph) currentText.append(txt)
                            }
                            "tab" -> if (inParagraph) currentText.append("    ")
                            "br", "cr" -> if (inParagraph) currentText.append("\n")
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "p" && inParagraph) {
                            result.add(
                                DocParagraph(
                                    text = currentText.toString(),
                                    isHeading = isHeading,
                                    isBold = isBold
                                )
                            )
                            inParagraph = false
                        }
                    }
                }
                event = parser.next()
            }
        } catch (_: Exception) {
        }
        return result
    }

    private fun parseXlsxRows(file: File): List<List<String>> {
        val entries = readZipEntries(file)
        val sharedStrings = mutableListOf<String>()

        entries["xl/sharedStrings.xml"]?.let { ssBytes ->
            try {
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(ssBytes), "UTF-8")
                var event = parser.eventType
                var inSi = false
                var sb = StringBuilder()
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && parser.name == "si") {
                        inSi = true
                        sb = StringBuilder()
                    } else if (event == XmlPullParser.START_TAG && parser.name == "t" && inSi) {
                        sb.append(parser.nextText())
                    } else if (event == XmlPullParser.END_TAG && parser.name == "si" && inSi) {
                        sharedStrings.add(sb.toString())
                        inSi = false
                    }
                    event = parser.next()
                }
            } catch (_: Exception) {}
        }

        val rows = mutableListOf<List<String>>()
        val sheetKeys = entries.keys
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()

        for (sheetKey in sheetKeys) {
            val sheetBytes = entries[sheetKey] ?: continue
            try {
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(sheetBytes), "UTF-8")
                var event = parser.eventType
                var currentRow = mutableListOf<String>()
                var cellType: String? = null
                var cellValue = ""

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when (parser.name) {
                                "row" -> currentRow = mutableListOf()
                                "c" -> {
                                    cellType = parser.getAttributeValue(null, "t")
                                    cellValue = ""
                                }
                                "v", "t" -> {
                                    val txt = parser.nextText()
                                    cellValue = if (cellType == "s") {
                                        val idx = txt.toIntOrNull() ?: -1
                                        sharedStrings.getOrElse(idx) { txt }
                                    } else {
                                        txt
                                    }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (parser.name) {
                                "c" -> currentRow.add(cellValue)
                                "row" -> {
                                    if (currentRow.any { it.isNotBlank() }) {
                                        rows.add(currentRow)
                                    }
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            } catch (_: Exception) {}
        }
        return rows
    }

    private fun parseCsvRows(file: File): List<List<String>> {
        return try {
            file.readLines().mapNotNull { line ->
                if (line.isBlank()) null
                else line.split(Regex(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)|\t"))
                    .map { it.trim().removeSurrounding("\"") }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parsePptxSlides(file: File): List<SlideData> {
        val entries = readZipEntries(file)
        val slideKeys = entries.keys
            .filter { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
            .sortedBy {
                Regex("\\d+").find(it)?.value?.toIntOrNull() ?: 0
            }

        val mediaBitmaps = entries.keys
            .filter { it.startsWith("ppt/media/") }
            .sorted()
            .mapNotNull { key ->
                entries[key]?.let { bytes ->
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }

        val slides = mutableListOf<SlideData>()
        slideKeys.forEachIndexed { index, key ->
            val xmlBytes = entries[key] ?: return@forEachIndexed
            val lines = mutableListOf<String>()
            try {
                val parser = Xml.newPullParser()
                parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
                var event = parser.eventType
                var paraSb = StringBuilder()
                var inPara = false

                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (parser.name == "p") {
                                inPara = true
                                paraSb = StringBuilder()
                            } else if (parser.name == "t" && inPara) {
                                paraSb.append(parser.nextText())
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            if (parser.name == "p" && inPara) {
                                val text = paraSb.toString().trim()
                                if (text.isNotEmpty()) lines.add(text)
                                inPara = false
                            }
                        }
                    }
                    event = parser.next()
                }
            } catch (_: Exception) {}

            val slideImg = mediaBitmaps.getOrNull(index)?.let { listOf(it) } ?: emptyList()
            slides.add(SlideData(index + 1, lines, slideImg))
        }
        return slides
    }

    private fun isZipFile(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return try {
            FileInputStream(file).use { fis ->
                val b0 = fis.read()
                val b1 = fis.read()
                b0 == 0x50 && b1 == 0x4B // 'P', 'K'
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun readZipEntries(file: File): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        try {
            ZipInputStream(FileInputStream(file)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.size < 15 * 1024 * 1024) {
                        map[entry.name] = zis.readBytes()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {}
        return map
    }

    private fun extractReadableTextFallback(file: File): String {
        return try {
            val raw = file.readText()
            raw.filter { it == '\n' || it == '\r' || it == '\t' || it.code in 32..126 }
        } catch (_: Exception) {
            ""
        }
    }

    private fun ensureArgb(bmp: Bitmap): Bitmap =
        if (bmp.config == Bitmap.Config.ARGB_8888) bmp
        else bmp.copy(Bitmap.Config.ARGB_8888, false)

    private fun ensureExt(name: String, ext: String): String =
        if (name.endsWith(ext, ignoreCase = true)) name else "$name$ext"

    private fun PDPageContentStream.writeSafeText(
        font: PDType1Font,
        size: Float,
        x: Float,
        y: Float,
        text: String
    ) {
        beginText()
        setFont(font, size)
        newLineAtOffset(x, y)
        showText(text.safeAscii())
        endText()
    }

    private fun wrapText(text: String, font: PDType1Font, size: Float, maxW: Float): List<String> {
        val words = text.safeAscii().split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            val w = try {
                font.getStringWidth(candidate) / 1000f * size
            } catch (_: Exception) {
                candidate.length * size * 0.52f
            }
            if (w > maxW && current.isNotEmpty()) {
                lines.add(current)
                current = word
            } else {
                current = candidate
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }

    private fun clipTextToWidth(text: String, font: PDType1Font, size: Float, maxW: Float): String {
        val clean = text.safeAscii()
        var out = clean
        while (out.isNotEmpty()) {
            val w = try {
                font.getStringWidth(out) / 1000f * size
            } catch (_: Exception) {
                out.length * size * 0.52f
            }
            if (w <= maxW) return out
            out = out.dropLast(1)
        }
        return ""
    }

    private fun String.safeAscii(): String = filter { it.code in 32..126 }
}
