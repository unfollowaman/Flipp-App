package com.example

/**
 * Honest summary and diagnostics produced by Flipp's structural PDF-to-Word (.docx) converter.
 */
data class PdfToWordConversionReport(
    val totalPages: Int,
    val convertedPages: Int,
    val digitalTextPages: Int,
    val scannedPagesDetected: Int,
    val ocrAppliedPages: Int,
    val ocrUnavailablePages: Int,
    val tablesDetected: Int,
    val imagesEmbedded: Int,
    val headingsDetected: Int,
    val multiColumnPages: Int,
    val ocrEngineAvailable: Boolean,
    val warnings: List<String> = emptyList()
)
