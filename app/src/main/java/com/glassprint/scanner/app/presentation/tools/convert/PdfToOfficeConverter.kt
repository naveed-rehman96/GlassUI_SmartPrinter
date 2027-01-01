package com.glassprint.scanner.app.presentation.tools.convert

import android.content.Context
import com.glassprint.scanner.app.presentation.tools.common.PdfToolsHelper
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object PdfToOfficeConverter {

    private fun ensurePdfBox(context: Context) {
        if (!PDFBoxResourceLoader.isReady()) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    /**
     * Extracts text per page from a PDF file using PDFBox.
     */
    fun extractPagesText(context: Context, pdfFile: File): List<String> {
        ensurePdfBox(context)
        val pages = mutableListOf<String>()
        PDDocument.load(pdfFile).use { doc ->
            val stripper = PDFTextStripper()
            val total = doc.numberOfPages
            for (p in 1..total) {
                stripper.startPage = p
                stripper.endPage = p
                val text = try {
                    stripper.getText(doc)?.trim().orEmpty()
                } catch (_: Exception) {
                    ""
                }
                pages.add(text)
            }
        }
        return pages
    }

    // =========================================================================
    // 1. PDF -> WORD (.docx)
    // =========================================================================
    fun convertPdfToWord(context: Context, pdfFile: File, outputName: String): File {
        val pagesText = extractPagesText(context, pdfFile)
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".docx"))

        val bodyBuilder = StringBuilder()
        pagesText.forEachIndexed { pageIdx, pageContent ->
            // Page heading
            bodyBuilder.append(
                """
                <w:p>
                    <w:pPr><w:spacing w:before="200" w:after="120"/></w:pPr>
                    <w:r>
                        <w:rPr><w:b/><w:color w:val="0066FF"/><w:sz w:val="26"/></w:rPr>
                        <w:t>Page ${pageIdx + 1}</w:t>
                    </w:r>
                </w:p>
                """.trimIndent()
            )

            val lines = pageContent.split("\n")
                .map { it.trimEnd() }
                .filter { it.isNotBlank() }

            if (lines.isEmpty()) {
                bodyBuilder.append(
                    """
                    <w:p>
                        <w:r>
                            <w:rPr><w:i/><w:color w:val="757575"/></w:rPr>
                            <w:t>[Scanned / Image Page ${pageIdx + 1}]</w:t>
                        </w:r>
                    </w:p>
                    """.trimIndent()
                )
            } else {
                for (line in lines) {
                    bodyBuilder.append(
                        """
                        <w:p>
                            <w:pPr><w:spacing w:after="100"/></w:pPr>
                            <w:r>
                                <w:rPr><w:sz w:val="22"/></w:rPr>
                                <w:t xml:space="preserve">${escapeXml(line)}</w:t>
                            </w:r>
                        </w:p>
                        """.trimIndent()
                    )
                }
            }

            if (pageIdx < pagesText.lastIndex) {
                bodyBuilder.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
            }
        }

        val documentXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
                <w:body>
                    $bodyBuilder
                    <w:sectPr>
                        <w:pgSz w:w="11906" w:h="16838"/>
                        <w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134"/>
                    </w:sectPr>
                </w:body>
            </w:document>
        """.trimIndent()

        val contentTypesXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
            </Types>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
            </Relationships>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", contentTypesXml)
            putZipEntry(zos, "_rels/.rels", relsXml)
            putZipEntry(zos, "word/document.xml", documentXml)
        }

        return outFile
    }

    // =========================================================================
    // 2. PDF -> EXCEL (.xlsx)
    // =========================================================================
    fun convertPdfToExcel(context: Context, pdfFile: File, outputName: String): File {
        val pagesText = extractPagesText(context, pdfFile)
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".xlsx"))

        val allRows = mutableListOf<List<String>>()
        allRows.add(listOf("Page", "Row", "Column 1", "Column 2", "Column 3", "Column 4"))

        pagesText.forEachIndexed { pageIdx, pageContent ->
            val lines = pageContent.split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            if (lines.isEmpty()) {
                allRows.add(listOf("Page ${pageIdx + 1}", "1", "[Image / Scanned Page]"))
            } else {
                lines.forEachIndexed { lineIdx, line ->
                    // Split tabular lines by 2+ spaces or tabs
                    val cols = line.split(Regex("\\s{2,}|\t"))
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val rowCells = mutableListOf("Page ${pageIdx + 1}", "${lineIdx + 1}")
                    rowCells.addAll(cols)
                    allRows.add(rowCells)
                }
            }
        }

        val sheetDataSb = StringBuilder()
        allRows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            sheetDataSb.append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cellVal ->
                val colRef = colName(cIdx) + rowNum
                val numVal = cellVal.toDoubleOrNull()
                if (numVal != null && cIdx >= 1) {
                    sheetDataSb.append("""<c r="$colRef"><v>$cellVal</v></c>""")
                } else {
                    sheetDataSb.append(
                        """<c r="$colRef" t="inlineStr"><is><t>${escapeXml(cellVal)}</t></is></c>"""
                    )
                }
            }
            sheetDataSb.append("</row>")
        }

        val sheetXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <sheetData>
                    $sheetDataSb
                </sheetData>
            </worksheet>
        """.trimIndent()

        val workbookXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
                      xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
                <sheets>
                    <sheet name="Extracted PDF Data" sheetId="1" r:id="rId1"/>
                </sheets>
            </workbook>
        """.trimIndent()

        val workbookRelsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
            </Relationships>
        """.trimIndent()

        val rootRelsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
            </Relationships>
        """.trimIndent()

        val contentTypesXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                <Default Extension="xml" ContentType="application/xml"/>
                <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
                <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
            </Types>
        """.trimIndent()

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            putZipEntry(zos, "[Content_Types].xml", contentTypesXml)
            putZipEntry(zos, "_rels/.rels", rootRelsXml)
            putZipEntry(zos, "xl/workbook.xml", workbookXml)
            putZipEntry(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml)
            putZipEntry(zos, "xl/worksheets/sheet1.xml", sheetXml)
        }

        return outFile
    }

    // =========================================================================
    // 3. PDF -> POWERPOINT (.pptx)
    // =========================================================================
    fun convertPdfToPpt(context: Context, pdfFile: File, outputName: String): File {
        val pagesText = extractPagesText(context, pdfFile)
            .ifEmpty { listOf("(Slide 1)") }
        val outFile = File(PdfToolsHelper.getOutputDir(context), ensureExt(outputName, ".pptx"))

        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            val slideOverrides = StringBuilder()
            val slideIdList = StringBuilder()
            val presRels = StringBuilder()

            pagesText.forEachIndexed { index, pageText ->
                val slideNum = index + 1
                val rId = "rIdSlide$slideNum"
                val slideId = 256 + index

                slideOverrides.append(
                    """<Override PartName="/ppt/slides/slide$slideNum.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
                )
                slideIdList.append(
                    """<p:sldId id="$slideId" r:id="$rId"/>"""
                )
                presRels.append(
                    """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide$slideNum.xml"/>"""
                )

                val lines = pageText.split("\n")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .ifEmpty { listOf("Slide $slideNum", "Extracted from ${pdfFile.name}") }

                val title = lines.first().take(80)
                val bodyLines = lines.drop(1).take(14)

                val bodyParagraphsXml = if (bodyLines.isEmpty()) {
                    """<a:p><a:r><a:rPr lang="en-US" sz="1800"/><a:t>${escapeXml(title)}</a:t></a:r></a:p>"""
                } else {
                    bodyLines.joinToString("") { line ->
                        """<a:p><a:r><a:rPr lang="en-US" sz="1600"/><a:t>• ${escapeXml(line)}</a:t></a:r></a:p>"""
                    }
                }

                val slideXml = """
                    <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                    <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                           xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                           xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                        <p:cSld>
                            <p:spTree>
                                <p:nvGrpSpPr>
                                    <p:cNvPr id="1" name=""/>
                                    <p:cNvGrpSpPr/>
                                    <p:nvPr/>
                                </p:nvGrpSpPr>
                                <p:grpSpPr/>
                                <p:sp>
                                    <p:nvSpPr>
                                        <p:cNvPr id="2" name="Title 1"/>
                                        <p:cNvSpPr/>
                                        <p:nvPr/>
                                    </p:nvSpPr>
                                    <p:spPr>
                                        <a:xfrm>
                                            <a:off x="685800" y="457200"/>
                                            <a:ext cx="7772400" cy="914400"/>
                                        </a:xfrm>
                                    </p:spPr>
                                    <p:txBody>
                                        <a:bodyPr/>
                                        <a:lstStyle/>
                                        <a:p>
                                            <a:r>
                                                <a:rPr lang="en-US" sz="2800" b="1"/>
                                                <a:t>${escapeXml(title)}</a:t>
                                            </a:r>
                                        </a:p>
                                    </p:txBody>
                                </p:sp>
                                <p:sp>
                                    <p:nvSpPr>
                                        <p:cNvPr id="3" name="Content 2"/>
                                        <p:cNvSpPr/>
                                        <p:nvPr/>
                                    </p:nvSpPr>
                                    <p:spPr>
                                        <a:xfrm>
                                            <a:off x="685800" y="1524000"/>
                                            <a:ext cx="7772400" cy="4800600"/>
                                        </a:xfrm>
                                    </p:spPr>
                                    <p:txBody>
                                        <a:bodyPr/>
                                        <a:lstStyle/>
                                        $bodyParagraphsXml
                                    </p:txBody>
                                </p:sp>
                            </p:spTree>
                        </p:cSld>
                    </p:sld>
                """.trimIndent()

                putZipEntry(zos, "ppt/slides/slide$slideNum.xml", slideXml)
            }

            val contentTypesXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                    <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                    <Default Extension="xml" ContentType="application/xml"/>
                    <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
                    $slideOverrides
                </Types>
            """.trimIndent()

            val rootRelsXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
                </Relationships>
            """.trimIndent()

            val presentationXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                                xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                    <p:sldIdLst>
                        $slideIdList
                    </p:sldIdLst>
                    <p:sldSz cx="9144000" cy="6858000" type="screen4x3"/>
                    <p:notesSz cx="6858000" cy="9144000"/>
                </p:presentation>
            """.trimIndent()

            val presentationRelsXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                    $presRels
                </Relationships>
            """.trimIndent()

            putZipEntry(zos, "[Content_Types].xml", contentTypesXml)
            putZipEntry(zos, "_rels/.rels", rootRelsXml)
            putZipEntry(zos, "ppt/presentation.xml", presentationXml)
            putZipEntry(zos, "ppt/_rels/presentation.xml.rels", presentationRelsXml)
        }

        return outFile
    }

    private fun putZipEntry(zos: ZipOutputStream, name: String, content: String) {
        val entry = ZipEntry(name)
        zos.putNextEntry(entry)
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun colName(colIdx: Int): String {
        var n = colIdx
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun escapeXml(input: String): String {
        val cleaned = input.filter {
            it == '\t' || it == '\n' || it == '\r' || it.code in 0x20..0xD7FF || it.code in 0xE000..0xFFFD
        }
        return cleaned
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }

    private fun ensureExt(name: String, ext: String): String =
        if (name.endsWith(ext, ignoreCase = true)) name else "$name$ext"
}
