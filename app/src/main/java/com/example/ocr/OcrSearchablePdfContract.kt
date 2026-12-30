package com.example.ocr

import com.example.pdfengine.PdfBoxEngineRuntime
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode

/**
 * Searchable PDF integration contract preparing the PDF Scanner and PDF export pipelines
 * for invisible text-layer injection (Problem 3 Goal #4).
 *
 * Normalizes OCR bounding boxes into PDF user-space coordinates so recognized text aligns
 * directly beneath scanned raster page images using PDF `RenderingMode.NEITHER`.
 */
data class SearchablePdfTextLine(
    val text: String,
    val bounds: OcrNormalizedBox,
    val confidence: Float
)

data class SearchablePdfPageLayer(
    val pageNumber: Int,
    val pageWidthPt: Float,
    val pageHeightPt: Float,
    val lines: List<SearchablePdfTextLine>,
    val averageConfidence: Float
)

interface PdfSearchableTextLayerBuilder {
    fun buildPageLayer(
        ocrPageResult: OcrPageResult,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): SearchablePdfPageLayer
}

/**
 * Default adapter converting [OcrPageResult] + target PDF page dimensions into a
 * [SearchablePdfPageLayer] and optionally stamping an invisible selectable text layer onto
 * a [PDPage] via PdfBox-Android.
 */
object PdfBoxSearchableTextOverlay : PdfSearchableTextLayerBuilder {

    override fun buildPageLayer(
        ocrPageResult: OcrPageResult,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): SearchablePdfPageLayer {
        val tokens = ocrPageResult.blocks.flatMap { block ->
            block.lines
                .filter { it.text.isNotBlank() }
                .map { line ->
                    SearchablePdfTextLine(
                        text = line.text.trim(),
                        bounds = line.bounds,
                        confidence = line.confidence
                    )
                }
        }
        return SearchablePdfPageLayer(
            pageNumber = ocrPageResult.pageNumber,
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            lines = tokens,
            averageConfidence = ocrPageResult.averageConfidence
        )
    }

    /**
     * Appends an invisible (`RenderingMode.NEITHER`) searchable text layer to [page] matching the
     * bounding boxes in [layer]. Intended for future PDF Scanner "Searchable PDF" export mode.
     */
    fun appendInvisibleTextLayer(
        document: PDDocument,
        page: PDPage,
        layer: SearchablePdfPageLayer
    ) {
        if (layer.lines.isEmpty()) return
        val font = PDType1Font.HELVETICA
        val pageW = page.mediaBox.width.coerceAtLeast(1f)
        val pageH = page.mediaBox.height.coerceAtLeast(1f)

        PDPageContentStream(
            document,
            page,
            PDPageContentStream.AppendMode.APPEND,
            true,
            true
        ).use { cs ->
            cs.setRenderingMode(RenderingMode.NEITHER)
            for (line in layer.lines) {
                val clean = filterWinAnsi(font, line.text)
                if (clean.isBlank()) continue
                val boxW = (line.bounds.width * pageW).coerceAtLeast(4f)
                val boxH = (line.bounds.height * pageH).coerceIn(5f, 48f)
                val fontSize = (boxH * 0.85f).coerceIn(5f, 44f)
                val pdfX = (line.bounds.left * pageW).coerceIn(0f, pageW - 4f)
                val pdfY = (pageH - line.bounds.bottom * pageH + fontSize * 0.15f).coerceIn(0f, pageH - 2f)

                val unscaledWidth = runCatching { (font.getStringWidth(clean) / 1000f) * fontSize }
                    .getOrElse { boxW }
                    .coerceAtLeast(1f)
                val horizontalScalePct = ((boxW / unscaledWidth) * 100f).coerceIn(40f, 220f)

                cs.beginText()
                cs.setFont(font, fontSize)
                cs.setHorizontalScaling(horizontalScalePct)
                cs.newLineAtOffset(pdfX, pdfY)
                cs.showText(clean)
                cs.endText()
            }
        }
    }

    private fun filterWinAnsi(font: PDType1Font, text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            if (cp == '\n'.code || cp == '\r'.code) {
                sb.append(' ')
            } else if (PdfBoxEngineRuntime.canEncodeCodePoint(font, cp)) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString().trim()
    }
}
