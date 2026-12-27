package com.example

import android.content.Context
import android.net.Uri
import com.example.pdfengine.PdfBoxDocumentEngine
import java.io.OutputStream

/**
 * Compression presets exposed by Compress PDF.
 * Callers passing "RECOMMENDED", "MAXIMUM", or "LOSSLESS" remain 100% compatible.
 */
enum class PdfCompressionPreset(
    val apiLevel: String,
    val title: String,
    val subtitle: String,
    val maxImageEdgePx: Int,
    val jpegQuality: Int,
    val minImageBytesThreshold: Int,
    val stripHeavyXmpMetadata: Boolean
) {
    RECOMMENDED(
        apiLevel = "RECOMMENDED",
        title = "Balanced",
        subtitle = "Optimizes large images & PDF streams with crisp readability",
        maxImageEdgePx = 1600,
        jpegQuality = 78,
        minImageBytesThreshold = 12 * 1024,
        stripHeavyXmpMetadata = false
    ),
    MAXIMUM(
        apiLevel = "MAXIMUM",
        title = "Maximum",
        subtitle = "Compact 1080px images for smallest size & fastest sharing",
        maxImageEdgePx = 1080,
        jpegQuality = 56,
        minImageBytesThreshold = 8 * 1024,
        stripHeavyXmpMetadata = true
    ),
    LOSSLESS(
        apiLevel = "LOSSLESS",
        title = "Lossless",
        subtitle = "Object-stream & unused-object cleanup with zero pixel change",
        maxImageEdgePx = Int.MAX_VALUE,
        jpegQuality = 100,
        minImageBytesThreshold = Int.MAX_VALUE,
        stripHeavyXmpMetadata = false
    );

    companion object {
        fun fromLevelString(level: String?): PdfCompressionPreset = when (level?.trim()?.uppercase()) {
            "MAXIMUM", "HIGH", "EXTREME" -> MAXIMUM
            "LOSSLESS" -> LOSSLESS
            else -> RECOMMENDED
        }
    }
}

data class PdfCompressionMetrics(
    val originalBytes: Long,
    val outputBytes: Long,
    val imagesAnalyzed: Int,
    val imagesOptimized: Int,
    val skippedNonLossyOrUnsupported: Int
)

/**
 * Bounded-memory PDF compressor facade delegating to [PdfBoxDocumentEngine].
 */
internal object PdfCompressionEngine {

    fun compress(
        context: Context,
        pdfUri: Uri,
        level: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfCompressionMetrics = PdfBoxDocumentEngine.compressPdf(
        context = context,
        pdfUri = pdfUri,
        level = level,
        outputStream = outputStream,
        onProgress = onProgress
    )
}
