package com.example.pdfengine.word

import com.example.PdfNormalizedRect

internal enum class DocAlignment(val ooxmlValue: String) {
    LEFT("left"),
    CENTER("center"),
    RIGHT("right"),
    JUSTIFIED("both")
}

internal enum class DocListKind {
    BULLET,
    NUMBERED
}

internal data class ExtractedSpan(
    val text: String,
    val leftPt: Float,
    val topPt: Float,
    val rightPt: Float,
    val bottomPt: Float,
    val baselinePt: Float,
    val fontSizePt: Float,
    val fontName: String,
    val isBold: Boolean,
    val isItalic: Boolean,
    val colorRgb: Int,
    val fromOcr: Boolean = false
) {
    val heightPt: Float get() = (bottomPt - topPt).coerceAtLeast(1f)
    val widthPt: Float get() = (rightPt - leftPt).coerceAtLeast(0f)
    val centerX: Float get() = (leftPt + rightPt) * 0.5f
}

internal data class ExtractedSegment(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
) {
    val isHorizontal: Boolean get() = kotlin.math.abs(y1 - y2) <= 1.2f && kotlin.math.abs(x2 - x1) >= 8f
    val isVertical: Boolean get() = kotlin.math.abs(x1 - x2) <= 1.2f && kotlin.math.abs(y2 - y1) >= 8f
    val minX: Float get() = minOf(x1, x2)
    val maxX: Float get() = maxOf(x1, x2)
    val minY: Float get() = minOf(y1, y2)
    val maxY: Float get() = maxOf(y1, y2)
}

internal data class EmbeddedMediaRef(
    val relationshipId: String,
    val targetPath: String,
    val contentType: String,
    val extension: String,
    val pixelWidth: Int,
    val pixelHeight: Int
)

internal data class ExtractedImagePlacement(
    val mediaRef: EmbeddedMediaRef,
    val leftPt: Float,
    val topPt: Float,
    val rightPt: Float,
    val bottomPt: Float
) {
    val widthPt: Float get() = (rightPt - leftPt).coerceAtLeast(12f)
    val heightPt: Float get() = (bottomPt - topPt).coerceAtLeast(12f)
    val normalizedAreaFraction: Float
        get() = widthPt * heightPt
}

internal data class PageLayoutExtraction(
    val pageNumber: Int,
    val displayWidthPt: Float,
    val displayHeightPt: Float,
    val spans: List<ExtractedSpan>,
    val segments: List<ExtractedSegment>,
    val images: List<ExtractedImagePlacement>,
    val hasRasterImages: Boolean,
    val isScannedPage: Boolean,
    val ocrApplied: Boolean,
    val ocrMissingWarning: String? = null
)

internal data class DocRun(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontSizePt: Float = 11f,
    val colorRgb: Int = 0x111111,
    val fontFamily: String? = null
)

internal sealed interface DocElement {
    val topPt: Float
    val leftPt: Float
    val bottomPt: Float

    data class Heading(
        val level: Int,
        val runs: List<DocRun>,
        val alignment: DocAlignment,
        override val topPt: Float,
        override val leftPt: Float,
        override val bottomPt: Float
    ) : DocElement

    data class Paragraph(
        val runs: List<DocRun>,
        val alignment: DocAlignment,
        val indentLeftPt: Float = 0f,
        val spaceBeforePt: Float = 0f,
        val spaceAfterPt: Float = 6f,
        val isItalicNote: Boolean = false,
        override val topPt: Float,
        override val leftPt: Float,
        override val bottomPt: Float
    ) : DocElement

    data class ListItem(
        val kind: DocListKind,
        val markerText: String,
        val runs: List<DocRun>,
        val indentLevel: Int = 0,
        override val topPt: Float,
        override val leftPt: Float,
        override val bottomPt: Float
    ) : DocElement

    data class Table(
        val columnWidthsPt: List<Float>,
        val rows: List<List<TableCell>>,
        val hasVisibleBorders: Boolean,
        override val topPt: Float,
        override val leftPt: Float,
        override val bottomPt: Float
    ) : DocElement

    data class Image(
        val placement: ExtractedImagePlacement,
        override val topPt: Float = placement.topPt,
        override val leftPt: Float = placement.leftPt,
        override val bottomPt: Float = placement.bottomPt
    ) : DocElement
}

internal data class TableCell(
    val paragraphs: List<List<DocRun>>,
    val alignment: DocAlignment = DocAlignment.LEFT,
    val isHeaderLike: Boolean = false
)

internal data class AnalyzedPageContent(
    val pageNumber: Int,
    val displayWidthPt: Float,
    val displayHeightPt: Float,
    val elements: List<DocElement>,
    val tablesDetected: Int,
    val headingsDetected: Int,
    val isMultiColumn: Boolean
)

internal fun mapPdfRectToVisual(
    pdfX0: Float,
    pdfY0: Float,
    pdfX1: Float,
    pdfY1: Float,
    boxLeft: Float,
    boxBottom: Float,
    boxWidth: Float,
    boxHeight: Float,
    rotation: Int
): PdfNormalizedRect {
    val corners = listOf(
        pdfX0 to pdfY0,
        pdfX1 to pdfY0,
        pdfX1 to pdfY1,
        pdfX0 to pdfY1
    )
    val rot = ((rotation % 360) + 360) % 360
    var minU = Float.POSITIVE_INFINITY
    var maxU = Float.NEGATIVE_INFINITY
    var minV = Float.POSITIVE_INFINITY
    var maxV = Float.NEGATIVE_INFINITY
    val safeW = boxWidth.coerceAtLeast(1f)
    val safeH = boxHeight.coerceAtLeast(1f)
    for ((px, py) in corners) {
        val u: Float
        val v: Float
        when (rot) {
            90 -> {
                u = (py - boxBottom) / safeH
                v = (px - boxLeft) / safeW
            }
            180 -> {
                u = 1f - (px - boxLeft) / safeW
                v = (py - boxBottom) / safeH
            }
            270 -> {
                u = 1f - (py - boxBottom) / safeH
                v = 1f - (px - boxLeft) / safeW
            }
            else -> {
                u = (px - boxLeft) / safeW
                v = 1f - (py - boxBottom) / safeH
            }
        }
        if (u < minU) minU = u
        if (u > maxU) maxU = u
        if (v < minV) minV = v
        if (v > maxV) maxV = v
    }
    return PdfNormalizedRect(minU, minV, maxU, maxV).normalized()
}
