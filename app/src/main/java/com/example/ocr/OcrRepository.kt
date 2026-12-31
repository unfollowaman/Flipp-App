package com.example.ocr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/**
 * Application-facing coroutine repository bridging Flipp tools (`PdfToText`, `PdfToWord`,
 * `PdfScanner`) with [OcrProcessor] and [OfflineOcrRegistry].
 */
object OcrRepository {

    fun availableLanguages(): List<OcrLanguageSpec> = OcrLanguageCatalog.bundledLanguages

    fun isOcrAvailable(context: Context): Boolean =
        OfflineOcrRegistry.getOrInitialize(context).isAvailable

    suspend fun recognizeImage(
        context: Context,
        imageUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrPageExtractionResult {
        val jobContext = currentCoroutineContext()
        return runInterruptible(Dispatchers.IO) {
            jobContext.ensureActive()
            OcrProcessor.recognizeImageUri(
                context = context,
                imageUri = imageUri,
                config = config,
                ocrEngine = ocrEngine,
                isCancelled = { !jobContext.isActive || Thread.currentThread().isInterrupted },
                onProgress = onProgress
            )
        }
    }

    suspend fun recognizeBitmap(
        context: Context,
        bitmap: Bitmap,
        config: OcrConfig = OcrConfig(),
        pageNumber: Int = 1,
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (OcrProgress) -> Unit = {},
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): OcrPageExtractionResult {
        val jobContext = currentCoroutineContext()
        return runInterruptible(computeDispatcher) {
            jobContext.ensureActive()
            OcrProcessor.recognizeImageBitmap(
                bitmap = bitmap,
                config = config,
                ocrEngine = ocrEngine,
                pageNumber = pageNumber,
                isCancelled = { !jobContext.isActive || Thread.currentThread().isInterrupted },
                onProgress = onProgress
            )
        }
    }

    suspend fun extractPdfText(
        context: Context,
        pdfUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrDocumentResult {
        val jobContext = currentCoroutineContext()
        return runInterruptible(Dispatchers.IO) {
            jobContext.ensureActive()
            OcrProcessor.extractPdfText(
                context = context,
                pdfUri = pdfUri,
                config = config,
                ocrEngine = ocrEngine,
                isCancelled = { !jobContext.isActive || Thread.currentThread().isInterrupted },
                onProgress = onProgress
            )
        }
    }

    /**
     * Future scanner hook: computes a [SearchablePdfPageLayer] from an already-processed scanned page
     * bitmap without mutating the bitmap or altering current scanner exports.
     */
    suspend fun buildSearchableLayerForBitmap(
        context: Context,
        pageNumber: Int,
        bitmap: Bitmap,
        pageWidthPt: Float,
        pageHeightPt: Float,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default
    ): SearchablePdfPageLayer? {
        val extraction = recognizeBitmap(
            context = context,
            bitmap = bitmap,
            config = config,
            pageNumber = pageNumber,
            ocrEngine = ocrEngine,
            computeDispatcher = computeDispatcher
        )
        val ocrResult = extraction.ocrResult ?: return null
        return PdfBoxSearchableTextOverlay.buildPageLayer(ocrResult, pageWidthPt, pageHeightPt)
    }

    fun cancelActive() {
        OcrProcessor.cancelActive()
    }
}
