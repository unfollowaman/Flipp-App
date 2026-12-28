package com.example.ocr

import android.graphics.Bitmap

/**
 * Axis-aligned bounding box in normalized 0..1 display-space coordinates (top-left origin)
 * relative to a rendered PDF page.
 */
data class OcrNormalizedBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    init {
        require(left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite()) {
            "OCR bounding box coordinates must be finite"
        }
    }

    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/**
 * Single recognized line of text produced by an offline OCR engine for a scanned or mixed PDF page.
 */
data class OcrRecognizedLine(
    val text: String,
    val bounds: OcrNormalizedBox,
    val confidence: Float = 1f,
    val estimatedFontSizePt: Float? = null,
    val isBold: Boolean = false
)

/**
 * Semantic block of recognized OCR lines grouped by reading region.
 */
data class OcrRecognizedBlock(
    val lines: List<OcrRecognizedLine>,
    val bounds: OcrNormalizedBox,
    val confidence: Float = 1f
)

/**
 * Output of running offline OCR on a single rendered PDF page.
 */
data class OcrPageResult(
    val pageNumber: Int,
    val blocks: List<OcrRecognizedBlock>,
    val averageConfidence: Float = 1f,
    val engineName: String = ""
) {
    val hasText: Boolean
        get() = blocks.any { block -> block.lines.any { it.text.isNotBlank() } }
}

/**
 * Shared offline OCR subsystem contract for Flipp (Problem 3 integration boundary).
 *
 * Implementations MUST operate 100% offline with zero network calls or remote uploads.
 * Callers (such as `PdfToWord` conversion) pass a single bounded page bitmap at a time so
 * memory remains predictable on 3–4 GB RAM devices.
 */
interface OfflineOcrEngine {
    val engineId: String
    val displayName: String
    val isAvailable: Boolean

    fun recognizePage(
        pageNumber: Int,
        pageBitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): OcrPageResult
}

/**
 * Default placeholder engine active until the dedicated offline OCR model/subsystem is installed.
 */
object UnavailableOfflineOcrEngine : OfflineOcrEngine {
    override val engineId: String = "unavailable"
    override val displayName: String = "Offline OCR (not yet installed)"
    override val isAvailable: Boolean = false

    override fun recognizePage(
        pageNumber: Int,
        pageBitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): OcrPageResult = OcrPageResult(
        pageNumber = pageNumber,
        blocks = emptyList(),
        averageConfidence = 0f,
        engineName = displayName
    )
}

/**
 * Process-wide registry where an offline OCR implementation registers itself at startup or in tests.
 */
object OfflineOcrRegistry {
    @Volatile
    private var currentEngine: OfflineOcrEngine = UnavailableOfflineOcrEngine

    fun get(): OfflineOcrEngine = currentEngine

    fun register(engine: OfflineOcrEngine) {
        currentEngine = engine
    }

    fun reset() {
        currentEngine = UnavailableOfflineOcrEngine
    }
}
