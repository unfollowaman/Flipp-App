package com.example.scanner

import android.graphics.Color as AndroidColor
import com.example.PagePoint
import com.example.PdfStroke
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Normalized 2D point in [0f, 1f] x [0f, 1f] relative to the source image dimensions.
 */
data class NormalizedPoint(
    val x: Float,
    val y: Float
) {
    fun clamped(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f)
    )

    fun distanceTo(other: NormalizedPoint): Float = hypot(x - other.x, y - other.y)
}

/**
 * Four corner vertices of a document boundary ordered clockwise:
 * topLeft -> topRight -> bottomRight -> bottomLeft.
 */
data class DocumentQuad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint
) {
    val corners: List<NormalizedPoint>
        get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun clamped(): DocumentQuad = DocumentQuad(
        topLeft = topLeft.clamped(),
        topRight = topRight.clamped(),
        bottomRight = bottomRight.clamped(),
        bottomLeft = bottomLeft.clamped()
    )

    fun isFullFrame(epsilon: Float = 0.005f): Boolean =
        topLeft.x <= epsilon && topLeft.y <= epsilon &&
            topRight.x >= 1f - epsilon && topRight.y <= epsilon &&
            bottomRight.x >= 1f - epsilon && bottomRight.y >= 1f - epsilon &&
            bottomLeft.x <= epsilon && bottomLeft.y >= 1f - epsilon

    /**
     * Computes polygon area in normalized [0, 1] units using the shoelace formula.
     */
    fun area(): Float {
        val pts = corners
        var sum = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            sum += (a.x * b.y) - (b.x * a.y)
        }
        return abs(sum) * 0.5f
    }

    /**
     * Checks whether the quadrilateral is strictly convex (non-self-intersecting).
     */
    fun isConvex(): Boolean {
        val pts = corners
        var sign = 0f
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-5f) return false
            if (sign == 0f) {
                sign = cross
            } else if (sign * cross < 0f) {
                return false
            }
        }
        return true
    }

    /**
     * Returns the minimum edge length across all four sides in normalized coordinates.
     */
    fun minEdgeLength(): Float = minOf(
        topLeft.distanceTo(topRight),
        topRight.distanceTo(bottomRight),
        bottomRight.distanceTo(bottomLeft),
        bottomLeft.distanceTo(topLeft)
    )

    fun isValidDocumentRegion(minArea: Float = 0.04f, minEdge: Float = 0.08f): Boolean {
        return isConvex() && area() >= minArea && minEdgeLength() >= minEdge
    }

    /**
     * Maximum Euclidean corner displacement compared to another quad (used for auto-capture stability).
     */
    fun maxCornerDelta(other: DocumentQuad): Float = maxOf(
        topLeft.distanceTo(other.topLeft),
        topRight.distanceTo(other.topRight),
        bottomRight.distanceTo(other.bottomRight),
        bottomLeft.distanceTo(other.bottomLeft)
    )

    fun withCornerUpdated(index: Int, point: NormalizedPoint): DocumentQuad {
        val clampedPoint = point.clamped()
        val candidate = when (index) {
            0 -> copy(topLeft = clampedPoint)
            1 -> copy(topRight = clampedPoint)
            2 -> copy(bottomRight = clampedPoint)
            3 -> copy(bottomLeft = clampedPoint)
            else -> this
        }
        return if (candidate.isValidDocumentRegion(minArea = 0.01f, minEdge = 0.04f)) {
            candidate
        } else {
            this
        }
    }

    companion object {
        val FULL_FRAME = DocumentQuad(
            topLeft = NormalizedPoint(0f, 0f),
            topRight = NormalizedPoint(1f, 0f),
            bottomRight = NormalizedPoint(1f, 1f),
            bottomLeft = NormalizedPoint(0f, 1f)
        )

        val DEFAULT_INSET = DocumentQuad(
            topLeft = NormalizedPoint(0.08f, 0.08f),
            topRight = NormalizedPoint(0.92f, 0.08f),
            bottomRight = NormalizedPoint(0.92f, 0.92f),
            bottomLeft = NormalizedPoint(0.08f, 0.92f)
        )

        /**
         * Orders four arbitrary points into clockwise TL, TR, BR, BL order.
         */
        fun fromUnorderedPoints(points: List<NormalizedPoint>): DocumentQuad {
            require(points.size == 4) { "DocumentQuad requires exactly 4 corner points" }
            val clamped = points.map { it.clamped() }
            val topLeft = clamped.minBy { it.x + it.y }
            val bottomRight = clamped.maxBy { it.x + it.y }
            val remaining = clamped.toMutableList().apply {
                remove(topLeft)
                remove(bottomRight)
            }
            val topRight = remaining.maxBy { it.x - it.y }
            val bottomLeft = remaining.firstOrNull { it !== topRight } ?: remaining.minBy { it.x - it.y }
            return DocumentQuad(topLeft, topRight, bottomRight, bottomLeft)
        }
    }
}

enum class EnhancementPreset(val label: String) {
    ORIGINAL("Original"),
    DOCUMENT("Document"),
    GRAYSCALE("Grayscale"),
    BLACK_WHITE("B&W")
}

/**
 * Non-destructive image adjustment parameters applied after perspective warp and rotation.
 */
data class ImageAdjustments(
    val preset: EnhancementPreset = EnhancementPreset.ORIGINAL,
    /** Brightness offset in [-1f, 1f], 0f = unchanged. */
    val brightness: Float = 0f,
    /** Contrast multiplier in [0.5f, 2.0f], 1f = unchanged. */
    val contrast: Float = 1f,
    /** Unsharp mask strength in [0f, 1f], 0f = off. */
    val sharpness: Float = 0f,
    /** Binarization threshold in [0f, 1f] used for Black & White mode (0.5f = balanced). */
    val threshold: Float = 0.52f
) {
    val isDefault: Boolean
        get() = preset == EnhancementPreset.ORIGINAL &&
            abs(brightness) < 0.005f &&
            abs(contrast - 1f) < 0.005f &&
            sharpness < 0.005f

    fun normalized(): ImageAdjustments = copy(
        brightness = brightness.coerceIn(-1f, 1f),
        contrast = contrast.coerceIn(0.5f, 2.0f),
        sharpness = sharpness.coerceIn(0f, 1f),
        threshold = threshold.coerceIn(0.05f, 0.95f)
    )
}

enum class AnnotationTool {
    PEN,
    ERASER
}

/**
 * Page-scoped freehand drawing state with complete undo/redo history.
 */
data class ScannerPageAnnotations(
    val strokes: List<PdfStroke> = emptyList(),
    val undoStack: List<List<PdfStroke>> = emptyList(),
    val redoStack: List<List<PdfStroke>> = emptyList()
) {
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()
    val hasAnnotations: Boolean get() = strokes.any { it.points.isNotEmpty() }

    fun addStroke(stroke: PdfStroke): ScannerPageAnnotations {
        if (stroke.points.isEmpty()) return this
        return copy(
            strokes = strokes + stroke,
            undoStack = (undoStack + listOf(strokes)).takeLast(MAX_HISTORY),
            redoStack = emptyList()
        )
    }

    /**
     * Erases any stroke whose polyline passes within [radiusNormalized] of [point].
     */
    fun eraseNear(point: PagePoint, radiusNormalized: Float = 0.035f): ScannerPageAnnotations {
        val remaining = strokes.filterNot { stroke -> strokeIntersectsPoint(stroke, point, radiusNormalized) }
        if (remaining.size == strokes.size) return this
        return copy(
            strokes = remaining,
            undoStack = (undoStack + listOf(strokes)).takeLast(MAX_HISTORY),
            redoStack = emptyList()
        )
    }

    fun undo(): ScannerPageAnnotations {
        if (undoStack.isEmpty()) return this
        val previous = undoStack.last()
        return copy(
            strokes = previous,
            undoStack = undoStack.dropLast(1),
            redoStack = (redoStack + listOf(strokes)).takeLast(MAX_HISTORY)
        )
    }

    fun redo(): ScannerPageAnnotations {
        if (redoStack.isEmpty()) return this
        val restored = redoStack.last()
        return copy(
            strokes = restored,
            undoStack = (undoStack + listOf(strokes)).takeLast(MAX_HISTORY),
            redoStack = redoStack.dropLast(1)
        )
    }

    fun clearAll(): ScannerPageAnnotations {
        if (strokes.isEmpty()) return this
        return copy(
            strokes = emptyList(),
            undoStack = (undoStack + listOf(strokes)).takeLast(MAX_HISTORY),
            redoStack = emptyList()
        )
    }

    companion object {
        private const val MAX_HISTORY = 40

        fun strokeIntersectsPoint(stroke: PdfStroke, target: PagePoint, radius: Float): Boolean {
            if (stroke.points.isEmpty()) return false
            val effectiveRadius = max(radius, stroke.width * 0.75f)
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                return hypot(p.x - target.x, p.y - target.y) <= effectiveRadius
            }
            for (i in 0 until stroke.points.size - 1) {
                val a = stroke.points[i]
                val b = stroke.points[i + 1]
                if (pointToSegmentDistance(target, a, b) <= effectiveRadius) {
                    return true
                }
            }
            return false
        }

        private fun pointToSegmentDistance(p: PagePoint, a: PagePoint, b: PagePoint): Float {
            val dx = b.x - a.x
            val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            if (lenSq <= 1e-8f) {
                return hypot(p.x - a.x, p.y - a.y)
            }
            val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq).coerceIn(0f, 1f)
            val projX = a.x + t * dx
            val projY = a.y + t * dy
            return hypot(p.x - projX, p.y - projY)
        }
    }
}

/**
 * Immutable original source of a scanned or imported page so edits remain non-destructive.
 */
sealed class ScannedPageSource {
    data class ImageFile(val file: File) : ScannedPageSource()
    data class ImportedPdfPage(
        val pdfFile: File,
        val pageIndex: Int,
        val sourceName: String
    ) : ScannedPageSource()
}

/**
 * One page inside the active PDF Scanner document.
 */
data class ScannedPage(
    val id: String = UUID.randomUUID().toString(),
    val source: ScannedPageSource,
    val detectedQuad: DocumentQuad = DocumentQuad.FULL_FRAME,
    val cropQuad: DocumentQuad = DocumentQuad.FULL_FRAME,
    val rotationDegrees: Int = 0,
    val adjustments: ImageAdjustments = ImageAdjustments(),
    val annotations: ScannerPageAnnotations = ScannerPageAnnotations(),
    val sourceLabel: String = "Scanned Page"
) {
    val normalizedRotation: Int
        get() = ((rotationDegrees % 360) + 360) % 360

    val requiresImageRasterization: Boolean
        get() = when (source) {
            is ScannedPageSource.ImageFile -> true
            is ScannedPageSource.ImportedPdfPage -> !cropQuad.isFullFrame() || !adjustments.isDefault
        }

    fun rotatedClockwise(): ScannedPage = copy(rotationDegrees = (normalizedRotation + 90) % 360)

    fun revertedToOriginal(): ScannedPage = copy(
        cropQuad = DocumentQuad.FULL_FRAME,
        rotationDegrees = 0,
        adjustments = ImageAdjustments()
    )
}

enum class ScannerStep {
    CAMERA,
    PAGE_EDIT,
    DOCUMENT_REVIEW,
    PAGE_ANNOTATE,
    EXPORT
}

enum class ScannerExportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF (A4)", "pdf", "application/pdf"),
    JPG("JPG Images", "jpg", "image/jpeg"),
    PNG("PNG Images", "png", "image/png")
}

enum class ScannerFlashMode(val label: String) {
    OFF("Off"),
    ON("On"),
    AUTO("Auto");

    fun next(): ScannerFlashMode = when (this) {
        OFF -> AUTO
        AUTO -> ON
        ON -> OFF
    }
}

object ScannerPenPalette {
    val INK_BLACK: Int = AndroidColor.rgb(26, 26, 26)
    val INK_BLUE: Int = AndroidColor.rgb(21, 101, 192)
    val INK_RED: Int = AndroidColor.rgb(211, 47, 47)
    val INK_GREEN: Int = AndroidColor.rgb(46, 125, 50)
    val HIGHLIGHT_YELLOW: Int = AndroidColor.argb(145, 255, 214, 10)

    val colors: List<Pair<String, Int>> = listOf(
        "Black" to INK_BLACK,
        "Blue" to INK_BLUE,
        "Red" to INK_RED,
        "Green" to INK_GREEN,
        "Highlight" to HIGHLIGHT_YELLOW
    )
}
