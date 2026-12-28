package com.example.ocr

/**
 * Page segmentation strategy forwarded to the offline OCR engine.
 */
enum class OcrPageSegMode {
    AUTO,
    SINGLE_COLUMN,
    SINGLE_BLOCK,
    SPARSE_TEXT
}

/**
 * Language model metadata for Flipp's offline OCR subsystem.
 */
data class OcrLanguageSpec(
    val code: String,
    val displayName: String,
    val scriptName: String,
    val assetPath: String?,
    val approxSizeBytes: Long,
    val isBundled: Boolean
)

/**
 * Immutable configuration for a single offline OCR job.
 */
data class OcrConfig(
    val language: String = OcrLanguageCatalog.ENGLISH.code,
    val pageSegMode: OcrPageSegMode = OcrPageSegMode.AUTO,
    val maxImageDimension: Int = 2000,
    val minUpscaleEdge: Int = 1000,
    val preprocessImages: Boolean = true,
    val minDigitalCharsPerPage: Int = 12,
    val lowConfidenceThresholdPercent: Int = 60
) {
    init {
        require(maxImageDimension in 480..3200) {
            "maxImageDimension must be within 480..3200"
        }
        require(minUpscaleEdge in 256..maxImageDimension) {
            "minUpscaleEdge must be within 256..maxImageDimension"
        }
        require(lowConfidenceThresholdPercent in 1..100) {
            "lowConfidenceThresholdPercent must be within 1..100"
        }
    }
}

enum class OcrPhase {
    PREPARING,
    CHECKING_DIGITAL_TEXT,
    RENDERING_PAGE,
    RECOGNIZING_TEXT,
    FINALIZING
}

/**
 * Structured progress update emitted by [OcrProcessor] / [OcrRepository].
 */
data class OcrProgress(
    val currentPage: Int,
    val totalPages: Int,
    val fraction: Float,
    val phase: OcrPhase,
    val message: String,
    val isUsingOcr: Boolean = false
)

enum class OcrSourceKind {
    IMAGE,
    PDF_DIGITAL,
    PDF_OCR,
    PDF_MIXED,
    PDF_BLANK,
    UNREADABLE
}

/**
 * Structured extraction output for one page (or a single standalone image).
 */
data class OcrPageExtractionResult(
    val pageNumber: Int,
    val sourceKind: OcrSourceKind,
    val text: String,
    val ocrResult: OcrPageResult? = null,
    val confidencePercent: Int? = null,
    val isLowConfidence: Boolean = false,
    val warning: String? = null
)

/**
 * Document-level extraction result combining digital PDF text and offline OCR pages in exact
 * page order, with confidence diagnostics and user-facing warnings.
 */
data class OcrDocumentResult(
    val pages: List<OcrPageExtractionResult>,
    val combinedText: String,
    val totalPages: Int,
    val digitalPages: Int,
    val ocrPages: Int,
    val blankPages: Int,
    val unreadablePages: Int,
    val averageConfidencePercent: Int?,
    val hasLowConfidencePages: Boolean,
    val warnings: List<String> = emptyList(),
    val engineName: String = "",
    val languageCode: String = OcrLanguageCatalog.ENGLISH.code
) {
    val usedOcr: Boolean get() = ocrPages > 0
    val isMixedDocument: Boolean get() = digitalPages > 0 && ocrPages > 0
}

/**
 * Typed domain exceptions produced by Flipp's offline OCR subsystem.
 */
sealed class OcrException(
    message: String,
    cause: Throwable? = null
) : RuntimeException(message, cause) {

    class UnsupportedLanguageException(val languageCode: String) : OcrException(
        "Offline OCR language '$languageCode' is not bundled in this build. Bundled languages: " +
            OcrLanguageCatalog.bundledLanguages.joinToString { "${it.displayName} (${it.code})" }
    )

    class ModelUnavailableException(
        message: String,
        cause: Throwable? = null
    ) : OcrException(message, cause)

    class EncryptedDocumentException(
        message: String = "This PDF is password-protected. Unlock it first before extracting text.",
        cause: Throwable? = null
    ) : OcrException(message, cause)

    class UnreadableDocumentException(
        message: String,
        cause: Throwable? = null
    ) : OcrException(message, cause)

    class EngineExecutionException(
        message: String,
        cause: Throwable? = null
    ) : OcrException(message, cause)
}
