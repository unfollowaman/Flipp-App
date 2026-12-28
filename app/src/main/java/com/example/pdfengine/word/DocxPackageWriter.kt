package com.example.pdfengine.word

import android.content.Context
import android.net.Uri
import com.example.PdfToWordConversionReport
import com.example.ScratchFileManager
import com.example.ocr.OfflineOcrEngine
import com.example.ocr.OfflineOcrRegistry
import com.example.pdfengine.PdfBoxEngineRuntime
import java.io.BufferedOutputStream
import java.io.BufferedWriter
import java.io.FileInputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * Production-grade structural PDF-to-Word (.docx) converter built on `PdfBox-Android` +
 * `OfflineOcrEngine` integration boundary.
 *
 * Streams `word/document.xml` to a scratch file and writes embedded media entries directly
 * into the ZIP archive page by page so 50–100 MB / 100-page PDFs execute cleanly within strict
 * 3–4 GB RAM budgets without buffering entire documents on the JVM heap.
 */
internal object PdfBoxWordConverter {

    private const val IO_COPY_BUFFER_BYTES = 64 * 1024
    private const val TWIPS_PER_PT = 20f
    private const val EMUS_PER_PT = 12700L

    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfToWordConversionReport {
        onProgress(0.06f, "Opening PDF...")
        return PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, scratchDir ->
            val totalPages = doc.numberOfPages
            val safeTotal = totalPages.coerceAtLeast(1)

            val docXmlScratch = java.io.File.createTempFile("docx_body_", ".xml", scratchDir)
            var digitalTextPages = 0
            var scannedPagesDetected = 0
            var ocrAppliedPages = 0
            var ocrUnavailablePages = 0
            var tablesDetected = 0
            var imagesEmbedded = 0
            var headingsDetected = 0
            var multiColumnPages = 0
            val warnings = mutableListOf<String>()

            var lastWidthTwips = (595f * TWIPS_PER_PT).roundToInt()
            var lastHeightTwips = (842f * TWIPS_PER_PT).roundToInt()
            var mediaRels: List<EmbeddedMediaRef> = emptyList()

            try {
                ZipOutputStream(BufferedOutputStream(outputStream, IO_COPY_BUFFER_BYTES)).use { zipOut ->
                    val extractor = PdfPageLayoutExtractor(doc, zipOut, ocrEngine)

                    BufferedWriter(OutputStreamWriter(docXmlScratch.outputStream(), Charsets.UTF_8), 32 * 1024).use { xmlWriter ->
                        xmlWriter.write(
                            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
            xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
  <w:body>
"""
                        )

                        for (pageIdx0 in 0 until totalPages) {
                            PdfBoxEngineRuntime.checkNotInterrupted()
                            val pageNum = pageIdx0 + 1
                            val extracted = extractor.extractPage(pageIdx0)
                            val analyzed = PdfStructuralAnalyzer.analyzePage(extracted)

                            lastWidthTwips = (analyzed.displayWidthPt * TWIPS_PER_PT).roundToInt().coerceAtLeast(1440)
                            lastHeightTwips = (analyzed.displayHeightPt * TWIPS_PER_PT).roundToInt().coerceAtLeast(1440)

                            if (extracted.isScannedPage) {
                                scannedPagesDetected++
                                if (extracted.ocrApplied) ocrAppliedPages++ else ocrUnavailablePages++
                            } else if (extracted.spans.isNotEmpty()) {
                                digitalTextPages++
                            }
                            if (extracted.ocrMissingWarning != null) {
                                warnings += extracted.ocrMissingWarning
                            }
                            tablesDetected += analyzed.tablesDetected
                            headingsDetected += analyzed.headingsDetected
                            if (analyzed.isMultiColumn) multiColumnPages++

                            if (pageIdx0 > 0) {
                                xmlWriter.write("    <w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>\n")
                            }
                            writeAnalyzedPageElements(xmlWriter, analyzed)

                            val frac = 0.10f + 0.78f * (pageNum.toFloat() / safeTotal.toFloat())
                            onProgress(frac, "Converting page $pageNum of $totalPages...")
                        }

                        xmlWriter.write(
                            """    <w:sectPr>
      <w:pgSz w:w="$lastWidthTwips" w:h="$lastHeightTwips"/>
      <w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/>
    </w:sectPr>
  </w:body>
</w:document>"""
                        )
                        xmlWriter.flush()
                    }

                    mediaRels = extractor.mediaRelationships
                    imagesEmbedded = mediaRels.size

                    onProgress(0.92f, "Packaging Word (.docx) archive...")

                    // Write [Content_Types].xml
                    zipOut.putNextEntry(ZipEntry("[Content_Types].xml"))
                    zipOut.write(buildContentTypesXml(mediaRels).toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()

                    // Write _rels/.rels
                    zipOut.putNextEntry(ZipEntry("_rels/.rels"))
                    zipOut.write(ROOT_RELS_XML.toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()

                    // Write word/styles.xml
                    zipOut.putNextEntry(ZipEntry("word/styles.xml"))
                    zipOut.write(WORD_STYLES_XML.toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()

                    // Write word/_rels/document.xml.rels
                    zipOut.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
                    zipOut.write(buildDocumentRelsXml(mediaRels).toByteArray(Charsets.UTF_8))
                    zipOut.closeEntry()

                    // Stream word/document.xml from scratch temp file cleanly
                    zipOut.putNextEntry(ZipEntry("word/document.xml"))
                    FileInputStream(docXmlScratch).use { bodyIn ->
                        PdfBoxEngineRuntime.copyStreamInterruptibly(bodyIn, zipOut)
                    }
                    zipOut.closeEntry()

                    zipOut.finish()
                    onProgress(0.97f, "Finalizing Word document...")
                }

                if (scannedPagesDetected > 0 && !ocrEngine.isAvailable) {
                    val summaryWarning =
                        "$scannedPagesDetected scanned/image-only page(s) detected. Offline OCR is not yet installed; page images were preserved instead of recognized text."
                    if (summaryWarning !in warnings) {
                        warnings.add(0, summaryWarning)
                    }
                }

                PdfToWordConversionReport(
                    totalPages = totalPages,
                    convertedPages = totalPages,
                    digitalTextPages = digitalTextPages,
                    scannedPagesDetected = scannedPagesDetected,
                    ocrAppliedPages = ocrAppliedPages,
                    ocrUnavailablePages = ocrUnavailablePages,
                    tablesDetected = tablesDetected,
                    imagesEmbedded = imagesEmbedded,
                    headingsDetected = headingsDetected,
                    multiColumnPages = multiColumnPages,
                    ocrEngineAvailable = ocrEngine.isAvailable,
                    warnings = warnings.distinct().take(6)
                )
            } finally {
                docXmlScratch.delete()
            }
        }
    }

    private fun writeAnalyzedPageElements(writer: BufferedWriter, page: AnalyzedPageContent) {
        var drawingId = page.pageNumber * 1000
        for (element in page.elements) {
            when (element) {
                is DocElement.Heading -> writeHeading(writer, element)
                is DocElement.Paragraph -> writeParagraph(writer, element)
                is DocElement.ListItem -> writeListItem(writer, element)
                is DocElement.Table -> writeTable(writer, element)
                is DocElement.Image -> writeImageParagraph(writer, element.placement, ++drawingId)
            }
        }
    }

    private fun writeHeading(writer: BufferedWriter, heading: DocElement.Heading) {
        val styleId = when (heading.level) {
            1 -> "Heading1"
            2 -> "Heading2"
            else -> "Heading3"
        }
        writer.write("    <w:p>\n      <w:pPr>\n")
        writer.write("        <w:pStyle w:val=\"$styleId\"/>\n")
        if (heading.alignment != DocAlignment.LEFT) {
            writer.write("        <w:jc w:val=\"${heading.alignment.ooxmlValue}\"/>\n")
        }
        writer.write("      </w:pPr>\n")
        writeRuns(writer, heading.runs)
        writer.write("    </w:p>\n")
    }

    private fun writeParagraph(writer: BufferedWriter, para: DocElement.Paragraph) {
        writer.write("    <w:p>\n      <w:pPr>\n")
        writer.write("        <w:pStyle w:val=\"Normal\"/>\n")
        if (para.alignment != DocAlignment.LEFT) {
            writer.write("        <w:jc w:val=\"${para.alignment.ooxmlValue}\"/>\n")
        }
        val indentTwips = (para.indentLeftPt * TWIPS_PER_PT).roundToInt()
        if (indentTwips > 0) {
            writer.write("        <w:ind w:left=\"$indentTwips\"/>\n")
        }
        val beforeTwips = (para.spaceBeforePt * TWIPS_PER_PT).roundToInt().coerceAtLeast(0)
        val afterTwips = (para.spaceAfterPt * TWIPS_PER_PT).roundToInt().coerceAtLeast(0)
        writer.write("        <w:spacing w:before=\"$beforeTwips\" w:after=\"$afterTwips\"/>\n")
        writer.write("      </w:pPr>\n")
        writeRuns(writer, para.runs)
        writer.write("    </w:p>\n")
    }

    private fun writeListItem(writer: BufferedWriter, item: DocElement.ListItem) {
        val leftTwips = (360 + item.indentLevel * 360)
        writer.write("    <w:p>\n      <w:pPr>\n")
        writer.write("        <w:pStyle w:val=\"ListParagraph\"/>\n")
        writer.write("        <w:ind w:left=\"$leftTwips\" w:hanging=\"240\"/>\n")
        writer.write("        <w:spacing w:before=\"0\" w:after=\"80\"/>\n")
        writer.write("      </w:pPr>\n")
        val markerRun = DocRun(
            text = "${item.markerText} ",
            isBold = item.kind == DocListKind.NUMBERED,
            fontSizePt = item.runs.firstOrNull()?.fontSizePt ?: 11f
        )
        writeRuns(writer, listOf(markerRun) + item.runs)
        writer.write("    </w:p>\n")
    }

    private fun writeTable(writer: BufferedWriter, table: DocElement.Table) {
        val totalWidthTwips = table.columnWidthsPt.sumOf { (it * TWIPS_PER_PT).roundToInt() }.coerceAtLeast(1440)
        writer.write("    <w:tbl>\n      <w:tblPr>\n")
        writer.write("        <w:tblW w:w=\"$totalWidthTwips\" w:type=\"dxa\"/>\n")
        if (table.hasVisibleBorders) {
            writer.write(
                """        <w:tblBorders>
          <w:top w:val="single" w:sz="6" w:space="0" w:color="333333"/>
          <w:left w:val="single" w:sz="6" w:space="0" w:color="333333"/>
          <w:bottom w:val="single" w:sz="6" w:space="0" w:color="333333"/>
          <w:right w:val="single" w:sz="6" w:space="0" w:color="333333"/>
          <w:insideH w:val="single" w:sz="4" w:space="0" w:color="888888"/>
          <w:insideV w:val="single" w:sz="4" w:space="0" w:color="888888"/>
        </w:tblBorders>
"""
            )
        } else {
            writer.write(
                """        <w:tblBorders>
          <w:top w:val="none"/><w:left w:val="none"/><w:bottom w:val="none"/>
          <w:right w:val="none"/><w:insideH w:val="single" w:sz="2" w:space="0" w:color="E0E0E0"/><w:insideV w:val="none"/>
        </w:tblBorders>
"""
            )
        }
        writer.write("      </w:tblPr>\n      <w:tblGrid>\n")
        for (colW in table.columnWidthsPt) {
            val wTwips = (colW * TWIPS_PER_PT).roundToInt().coerceAtLeast(360)
            writer.write("        <w:gridCol w:w=\"$wTwips\"/>\n")
        }
        writer.write("      </w:tblGrid>\n")

        for (row in table.rows) {
            writer.write("      <w:tr>\n")
            for ((colIdx, cell) in row.withIndex()) {
                val cellWidthTwips = (table.columnWidthsPt.getOrElse(colIdx) { 72f } * TWIPS_PER_PT)
                    .roundToInt().coerceAtLeast(360)
                writer.write("        <w:tc>\n          <w:tcPr>\n")
                writer.write("            <w:tcW w:w=\"$cellWidthTwips\" w:type=\"dxa\"/>\n")
                if (cell.isHeaderLike) {
                    writer.write("            <w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"F2F2F2\"/>\n")
                }
                writer.write("          </w:tcPr>\n")
                for (paraRuns in cell.paragraphs) {
                    writer.write("          <w:p>\n            <w:pPr><w:spacing w:before=\"40\" w:after=\"40\"/></w:pPr>\n")
                    writeRuns(writer, paraRuns, indentPrefix = "            ")
                    writer.write("          </w:p>\n")
                }
                writer.write("        </w:tc>\n")
            }
            writer.write("      </w:tr>\n")
        }
        writer.write("    </w:tbl>\n")
    }

    private fun writeImageParagraph(writer: BufferedWriter, img: ExtractedImagePlacement, drawingId: Int) {
        val maxPageWidthPt = 480f
        val scale = if (img.widthPt > maxPageWidthPt) maxPageWidthPt / img.widthPt else 1f
        val cx = (img.widthPt * scale * EMUS_PER_PT).toLong().coerceAtLeast(EMUS_PER_PT * 16)
        val cy = (img.heightPt * scale * EMUS_PER_PT).toLong().coerceAtLeast(EMUS_PER_PT * 16)
        val rId = img.mediaRef.relationshipId
        writer.write(
            """    <w:p>
      <w:r>
        <w:drawing>
          <wp:inline distT="0" distB="0" distL="0" distR="0">
            <wp:extent cx="$cx" cy="$cy"/>
            <wp:docPr id="$drawingId" name="Image $drawingId"/>
            <a:graphic>
              <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                <pic:pic>
                  <pic:nvPicPr>
                    <pic:cNvPr id="$drawingId" name="image_$drawingId.${img.mediaRef.extension}"/>
                    <pic:cNvPicPr/>
                  </pic:nvPicPr>
                  <pic:blipFill>
                    <a:blip r:embed="$rId"/>
                    <a:stretch><a:fillRect/></a:stretch>
                  </pic:blipFill>
                  <pic:spPr>
                    <a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>
                    <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                  </pic:spPr>
                </pic:pic>
              </a:graphicData>
            </a:graphic>
          </wp:inline>
        </w:drawing>
      </w:r>
    </w:p>
"""
        )
    }

    private fun writeRuns(writer: BufferedWriter, runs: List<DocRun>, indentPrefix: String = "      ") {
        for (run in runs) {
            writer.write("$indentPrefix<w:r>\n")
            val halfPts = (run.fontSizePt * 2f).roundToInt().coerceIn(12, 144)
            val colorHex = "%06X".format(run.colorRgb and 0xFFFFFF)
            writer.write("$indentPrefix  <w:rPr>")
            if (run.isBold) writer.write("<w:b/>")
            if (run.isItalic) writer.write("<w:i/>")
            writer.write("<w:sz w:val=\"$halfPts\"/><w:szCs w:val=\"$halfPts\"/>")
            if (colorHex != "111111" && colorHex != "000000") {
                writer.write("<w:color w:val=\"$colorHex\"/>")
            }
            writer.write("</w:rPr>\n")
            writer.write("$indentPrefix  <w:t xml:space=\"preserve\">")
            writeEscapedXml(writer, run.text)
            writer.write("</w:t>\n")
            writer.write("$indentPrefix</w:r>\n")
        }
    }

    internal fun writeEscapedXml(writer: BufferedWriter, raw: String) {
        for (ch in raw) {
            val code = ch.code
            val validXmlChar = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (!validXmlChar) continue
            when (ch) {
                '&' -> writer.write("&amp;")
                '<' -> writer.write("&lt;")
                '>' -> writer.write("&gt;")
                '"' -> writer.write("&quot;")
                '\'' -> writer.write("&apos;")
                else -> writer.write(code)
            }
        }
    }

    private fun buildContentTypesXml(media: List<EmbeddedMediaRef>): String {
        val extensions = linkedMapOf(
            "rels" to "application/vnd.openxmlformats-package.relationships+xml",
            "xml" to "application/xml"
        )
        for (m in media) {
            extensions.putIfAbsent(m.extension, m.contentType)
        }
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append('\n')
        sb.append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        sb.append('\n')
        for ((ext, ctype) in extensions) {
            sb.append("""  <Default Extension="$ext" ContentType="$ctype"/>""").append('\n')
        }
        sb.append("""  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""").append('\n')
        sb.append("""  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""").append('\n')
        sb.append("</Types>")
        return sb.toString()
    }

    private fun buildDocumentRelsXml(media: List<EmbeddedMediaRef>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""").append('\n')
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""").append('\n')
        sb.append("""  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""").append('\n')
        for (m in media) {
            val relTarget = m.targetPath.removePrefix("word/")
            sb.append("""  <Relationship Id="${m.relationshipId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$relTarget"/>""").append('\n')
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private const val ROOT_RELS_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private const val WORD_STYLES_XML = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:rPr><w:sz w:val="22"/><w:szCs w:val="22"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading1">
    <w:name w:val="heading 1"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="240" w:after="120"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="36"/><w:szCs w:val="36"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading2">
    <w:name w:val="heading 2"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="200" w:after="100"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="30"/><w:szCs w:val="30"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="Heading3">
    <w:name w:val="heading 3"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:spacing w:before="160" w:after="80"/></w:pPr>
    <w:rPr><w:b/><w:sz w:val="24"/><w:szCs w:val="24"/></w:rPr>
  </w:style>
  <w:style w:type="paragraph" w:styleId="ListParagraph">
    <w:name w:val="List Paragraph"/>
    <w:basedOn w:val="Normal"/>
    <w:pPr><w:ind w:left="720"/></w:pPr>
  </w:style>
</w:styles>"""
}
