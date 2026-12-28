package com.example.ocr

import android.content.Context
import android.graphics.Bitmap

/**
 * Axis-aligned bounding box in normalized 0..1 display-space coordinates (top-left origin)
 * relative to a rendered PDF page or source image.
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
 * Output of running offline OCR on a single rendered PDF page or raster image.
 */
data class OcrPageResult(
    val pageNumber: Int,
    val blocks: List<OcrRecognizedBlock>,
    val averageConfidence: Float = 1f,
    val engineName: String = ""
) {
    val hasText: Boolean
        get() = blocks.any { block -> block.lines.any { it.text.isNotBlank() } }

    fun toPlainText(): String {
        if (blocks.isEmpty()) return ""
        return blocks.mapNotNull { block ->
            val blockText = block.lines
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            blockText.takeIf { it.isNotEmpty() }
        }.joinToString("\n\n")
    }
}

/**
 * Shared offline OCR subsystem contract for Flipp (used by PDF-to-Word, PDF-to-Text, and Scanner).
 *
 * Implementations MUST operate 100% offline with zero network calls or remote uploads.
 * Callers pass a single bounded page bitmap at a time so memory remains predictable on 3–4 GB RAM devices.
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
 * Extended offline OCR engine supporting language/segmentation configuration, engine progress,
 * and cooperative cancellation (`stopCurrentRecognition`).
 */
interface ConfigurableOfflineOcrEngine : OfflineOcrEngine {
    val supportedLanguageCodes: Set<String>

    fun recognizePage(
        pageNumber: Int,
        pageBitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        config: OcrConfig,
        onProgressPercent: (Int) -> Unit = {}
    ): OcrPageResult

    fun stopCurrentRecognition()
}

/**
 * Default placeholder engine active only when no offline OCR backend has been initialized or
 * when explicitly reset in isolated unit tests.
 */
object UnavailableOfflineOcrEngine : OfflineOcrEngine {
    override val engineId: String = "unavailable"
    override val displayName: String = "Offline OCR (unavailable)"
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
 * Process-wide registry where Flipp's offline OCR engine registers itself at startup or in tests.
 */
object OfflineOcrRegistry {
    @Volatile
    private var currentEngine: OfflineOcrEngine = UnavailableOfflineOcrEngine

    @Volatile
    private var explicitlyReset: Boolean = false

    fun get(): OfflineOcrEngine = currentEngine

    fun getOrInitialize(context: Context): OfflineOcrEngine {
        val current = currentEngine
        if (current.isAvailable || explicitlyReset) return current
        return FlippOcrSubsystem.initializeIfBundled(context) ?: currentEngine
    }

    fun register(engine: OfflineOcrEngine) {
        explicitlyReset = false
        currentEngine = engine
    }

    fun reset() {
        explicitlyReset = true
        currentEngine = UnavailableOfflineOcrEngine
    }

    internal fun clearResetFlag() {
        explicitlyReset = false
    }
}
