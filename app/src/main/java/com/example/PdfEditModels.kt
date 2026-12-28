package com.example

/**
 * Top-left normalized bounding rectangle (0..1) relative to rendered visual page dimensions,
 * matching [PageViewport] coordinates.
 */
data class PdfNormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)

    fun normalized(): PdfNormalizedRect {
        val l = minOf(left, right).coerceIn(0f, 1f)
        val r = maxOf(left, right).coerceIn(0f, 1f)
        val t = minOf(top, bottom).coerceIn(0f, 1f)
        val b = maxOf(top, bottom).coerceIn(0f, 1f)
        return PdfNormalizedRect(l, t, r, b)
    }

    fun containsPoint(point: PagePoint, padding: Float = 0.008f): Boolean {
        val n = normalized()
        return point.x >= (n.left - padding) &&
            point.x <= (n.right + padding) &&
            point.y >= (n.top - padding) &&
            point.y <= (n.bottom + padding)
    }

    fun intersects(other: PdfNormalizedRect, tolerance: Float = 0f): Boolean {
        val a = normalized()
        val b = other.normalized()
        return a.right + tolerance >= b.left &&
            a.left - tolerance <= b.right &&
            a.bottom + tolerance >= b.top &&
            a.top - tolerance <= b.bottom
    }
}

enum class PdfTextBlockEditability {
    EDITABLE,
    LIMITED_FONT_ENCODING,
    NON_TEXT_OR_SCANNED
}

/**
 * Detected native text block inside an existing PDF page for inspection, selection, and genuine modification.
 */
data class PdfEditableTextBlock(
    val id: String,
    val pageNumber: Int,
    val blockOrder: Int,
    val bounds: PdfNormalizedRect,
    val baselineNormY: Float,
    val text: String,
    val fontSizePt: Float,
    val isBold: Boolean,
    val isItalic: Boolean,
    val colorArgb: Int,
    val fontName: String,
    val editability: PdfTextBlockEditability
)

data class PdfPageInspectionResult(
    val pageNumber: Int,
    val textBlocks: List<PdfEditableTextBlock>,
    val hasRasterImages: Boolean,
    val isLikelyScannedOrVectorOnly: Boolean,
    val limitationNotice: String? = null
)

/**
 * Genuine content-stream operations targeting native PDF text on specific 1-based pages.
 */
sealed interface PdfContentOperation {
    val pageNumber: Int

    data class ReplaceText(
        override val pageNumber: Int,
        val blockId: String,
        val originalBounds: PdfNormalizedRect,
        val baselineNormY: Float,
        val originalText: String,
        val newText: String,
        val fontSizePt: Float,
        val isBold: Boolean,
        val isItalic: Boolean,
        val colorArgb: Int
    ) : PdfContentOperation

    data class DeleteText(
        override val pageNumber: Int,
        val blockId: String,
        val originalBounds: PdfNormalizedRect,
        val originalText: String
    ) : PdfContentOperation

    data class InsertText(
        override val pageNumber: Int,
        val position: PagePoint,
        val text: String,
        val fontSizePt: Float,
        val isBold: Boolean,
        val isItalic: Boolean,
        val colorArgb: Int
    ) : PdfContentOperation
}

/**
 * Rectangular region marked for permanent, irreversible removal from the exported PDF.
 */
data class PdfRedactionRegion(
    val id: String,
    val pageNumber: Int,
    val bounds: PdfNormalizedRect
)

data class PdfEditExportResult(
    val pagesModified: Int,
    val textBlocksReplaced: Int,
    val textBlocksDeleted: Int,
    val textBlocksInserted: Int,
    val redactionsApplied: Int,
    val redactedTextOperatorsRemoved: Int,
    val redactedImageRegionsZeroed: Int,
    val redactedAnnotationsRemoved: Int,
    val metadataSanitized: Boolean,
    val warnings: List<String> = emptyList()
)

data class PdfRectBounds(
    val minX: Float,
    val minY: Float,
    val maxX: Float,
    val maxY: Float
) {
    val width: Float get() = (maxX - minX).coerceAtLeast(0f)
    val height: Float get() = (maxY - minY).coerceAtLeast(0f)

    fun intersects(other: PdfRectBounds, tolerance: Float = 0.5f): Boolean {
        return maxX + tolerance >= other.minX &&
            minX - tolerance <= other.maxX &&
            maxY + tolerance >= other.minY &&
            minY - tolerance <= other.maxY
    }
}

fun PdfPageGeometry.toNormalizedPoint(pdfX: Float, pdfY: Float): PagePoint {
    val safeW = width.coerceAtLeast(1f)
    val safeH = height.coerceAtLeast(1f)
    val rot = ((rotation % 360) + 360) % 360
    return when (rot) {
        90 -> PagePoint(
            x = ((pdfY - bottom) / safeH).coerceIn(0f, 1f),
            y = ((pdfX - left) / safeW).coerceIn(0f, 1f)
        )
        180 -> PagePoint(
            x = (1f - (pdfX - left) / safeW).coerceIn(0f, 1f),
            y = ((pdfY - bottom) / safeH).coerceIn(0f, 1f)
        )
        270 -> PagePoint(
            x = (1f - (pdfY - bottom) / safeH).coerceIn(0f, 1f),
            y = (1f - (pdfX - left) / safeW).coerceIn(0f, 1f)
        )
        else -> PagePoint(
            x = ((pdfX - left) / safeW).coerceIn(0f, 1f),
            y = (1f - (pdfY - bottom) / safeH).coerceIn(0f, 1f)
        )
    }
}

fun PdfPageGeometry.toPdfRect(norm: PdfNormalizedRect): PdfRectBounds {
    val n = norm.normalized()
    val p1 = toPdfPoint(PagePoint(n.left, n.top))
    val p2 = toPdfPoint(PagePoint(n.right, n.bottom))
    return PdfRectBounds(
        minX = minOf(p1.x, p2.x),
        minY = minOf(p1.y, p2.y),
        maxX = maxOf(p1.x, p2.x),
        maxY = maxOf(p1.y, p2.y)
    )
}
