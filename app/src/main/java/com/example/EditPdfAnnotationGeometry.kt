package com.example

data class PagePoint(val x: Float, val y: Float)

data class PdfPoint(val x: Float, val y: Float)

data class PdfTextMatrix(
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
    val x: Float,
    val y: Float
)

data class PdfStroke(
    val points: List<PagePoint>,
    val colorArgb: Int,
    /** Stroke width as a fraction of the displayed page width. */
    val width: Float
)

enum class PdfShapeKind(val label: String) {
    RECTANGLE("Box"),
    OVAL("Circle"),
    LINE("Line")
}

data class PdfShapeAnnotation(
    val kind: PdfShapeKind,
    val start: PagePoint,
    val end: PagePoint,
    val colorArgb: Int,
    /** Stroke width as a fraction of the displayed page width. */
    val strokeWidth: Float
)

data class PdfTextAnnotation(
    val text: String,
    val position: PagePoint,
    val colorArgb: Int,
    /** Font size as a fraction of the displayed page width. */
    val fontSize: Float
)

data class PageAnnotationSet(
    val strokes: List<PdfStroke> = emptyList(),
    val text: PdfTextAnnotation? = null,
    val shapes: List<PdfShapeAnnotation> = emptyList()
) {
    val isEmpty: Boolean
        get() = strokes.none { it.points.isNotEmpty() } &&
            text?.text.isNullOrBlank() &&
            shapes.isEmpty()

    val editCount: Int
        get() = strokes.count { it.points.isNotEmpty() } +
            shapes.size +
            if (!text?.text.isNullOrBlank()) 1 else 0
}

const val DEFAULT_TEXT_FONT_SIZE_RATIO = 0.05f

data class PageViewport(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun screenToPage(x: Float, y: Float): PagePoint? {
        if (x < left || x > right || y < top || y > bottom || width <= 0f || height <= 0f) return null
        return PagePoint((x - left) / width, (y - top) / height)
    }

    fun screenToPageClamped(x: Float, y: Float): PagePoint? {
        if (width <= 0f || height <= 0f) return null
        return PagePoint(
            x = ((x - left) / width).coerceIn(0f, 1f),
            y = ((y - top) / height).coerceIn(0f, 1f)
        )
    }

    fun pageToScreen(point: PagePoint): PagePoint = PagePoint(
        left + point.x * width,
        top + point.y * height
    )

    fun normalizedStrokeWidth(screenPixels: Float): Float = screenPixels / width

    fun screenStrokeWidth(normalizedWidth: Float): Float = normalizedWidth * width

    companion object {
        fun fit(containerWidth: Float, containerHeight: Float, pageWidth: Float, pageHeight: Float): PageViewport {
            if (containerWidth <= 0f || containerHeight <= 0f || pageWidth <= 0f || pageHeight <= 0f) {
                return PageViewport(0f, 0f, 0f, 0f)
            }
            val scale = minOf(containerWidth / pageWidth, containerHeight / pageHeight)
            val width = pageWidth * scale
            val height = pageHeight * scale
            return PageViewport(
                left = (containerWidth - width) / 2f,
                top = (containerHeight - height) / 2f,
                width = width,
                height = height
            )
        }
    }
}

data class PdfPageGeometry(
    val left: Float,
    val bottom: Float,
    val width: Float,
    val height: Float,
    val rotation: Int
) {
    private val normalizedRotation: Int get() = ((rotation % 360) + 360) % 360
    val displayWidth: Float get() = if (normalizedRotation == 90 || normalizedRotation == 270) height else width
    val displayHeight: Float get() = if (normalizedRotation == 90 || normalizedRotation == 270) width else height

    fun toPdfPoint(point: PagePoint): PdfPoint = when (normalizedRotation) {
        90 -> PdfPoint(left + point.y * width, bottom + point.x * height)
        180 -> PdfPoint(left + (1f - point.x) * width, bottom + point.y * height)
        270 -> PdfPoint(left + (1f - point.y) * width, bottom + (1f - point.x) * height)
        else -> PdfPoint(left + point.x * width, bottom + (1f - point.y) * height)
    }

    /**
     * Computes the PDF text matrix (a, b, c, d, x, y) in unrotated PDF user space so text reads
     * upright from left to right on pages with /Rotate 0, 90, 180, or 270.
     */
    fun textMatrixFor(baselinePoint: PagePoint): PdfTextMatrix {
        val pdfPoint = toPdfPoint(baselinePoint)
        return when (normalizedRotation) {
            90 -> PdfTextMatrix(0f, 1f, -1f, 0f, pdfPoint.x, pdfPoint.y)
            180 -> PdfTextMatrix(-1f, 0f, 0f, -1f, pdfPoint.x, pdfPoint.y)
            270 -> PdfTextMatrix(0f, -1f, 1f, 0f, pdfPoint.x, pdfPoint.y)
            else -> PdfTextMatrix(1f, 0f, 0f, 1f, pdfPoint.x, pdfPoint.y)
        }
    }
}
