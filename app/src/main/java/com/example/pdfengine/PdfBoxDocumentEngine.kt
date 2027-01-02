package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.PageAnnotationSet
import com.example.PdfCompressionMetrics
import com.example.PdfContentOperation
import com.example.PdfEditExportResult
import com.example.PdfPageGeometry
import com.example.PdfPageInspectionResult
import com.example.PdfRedactionRegion
import com.example.PdfToWordConversionReport
import com.example.ocr.OcrConfig
import com.example.ocr.OcrDocumentResult
import com.example.ocr.OcrPageExtractionResult
import com.example.ocr.OcrProgress
import com.example.ocr.OfflineOcrEngine
import com.example.ocr.OfflineOcrRegistry
import com.example.pdfengine.edit.PdfBoxDocumentEditCoordinator
import com.example.scanner.DocumentImageProcessor
import com.example.scanner.ScannedPage
import java.io.File
import java.io.OutputStream

/**
 * Unified production PDF engine facade backed exclusively by PdfBox-Android (`2.0.27.0`)
 * and Bouncy Castle (`1.87`), with zero legacy iTextG or SpongyCastle dependencies.
 *
 * Isolates all PDF parsing, creation, manipulation, encryption/decryption, compression,
 * stamping, and text extraction behind application-domain contracts.
 */
object PdfBoxDocumentEngine {

    fun ensureInitialized(context: Context) =
        PdfBoxEngineRuntime.ensureInitialized(context)

    fun isPdfEncrypted(context: Context, pdfUri: Uri): Boolean =
        PdfBoxSecurityAndInspection.isPdfEncrypted(context, pdfUri)

    fun validateUnencryptedPdfAndCountPages(context: Context, pdfUri: Uri): Int =
        PdfBoxSecurityAndInspection.validateUnencryptedPdfAndCountPages(context, pdfUri)

    fun getPdfPageGeometry(context: Context, pdfUri: Uri, pageIndex: Int): PdfPageGeometry =
        PdfBoxSecurityAndInspection.getPdfPageGeometry(context, pdfUri, pageIndex)

    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxSecurityAndInspection.protectPdf(context, pdfUri, password, outputStream, onProgress)

    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        credential: PilotPasswordCredential,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxSecurityAndInspection.protectPdf(context, pdfUri, credential, outputStream, onProgress)

    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxSecurityAndInspection.unlockPdf(context, pdfUri, password, outputStream, onProgress)

    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        credential: PilotPasswordCredential?,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxSecurityAndInspection.unlockPdf(context, pdfUri, credential, outputStream, onProgress)

    fun combineImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSizeOption: String,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        orientation: String = "PORTRAIT"
    ) = PdfBoxManipulationAndAuthoring.combineImagesToPdf(
        context, imageUris, pageSizeOption, outputStream, onProgress, orientation
    )

    fun mergePdfs(
        context: Context,
        pdfUris: List<Uri>,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.mergePdfs(context, pdfUris, outputStream, onProgress, onStageProgress)

    fun splitPdf(
        context: Context,
        pdfUri: Uri,
        startPage: Int,
        endPage: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.splitPdf(context, pdfUri, startPage, endPage, outputStream, onProgress)

    fun splitPdfEveryNPages(
        context: Context,
        pdfUri: Uri,
        n: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.splitPdfEveryNPages(context, pdfUri, n, outputStream, onProgress, onStageProgress)

    fun deletePdfPages(
        context: Context,
        pdfUri: Uri,
        pagesToDelete: Set<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.deletePdfPages(context, pdfUri, pagesToDelete, outputStream, onProgress)

    fun reorderPdfPages(
        context: Context,
        pdfUri: Uri,
        newOrder: List<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.reorderPdfPages(context, pdfUri, newOrder, outputStream, onProgress)

    fun textToPdf(
        context: Context,
        text: String,
        pageSizeOption: String,
        fontSize: Float,
        margin: Float,
        alignment: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.textToPdf(
        context, text, pageSizeOption, fontSize, margin, alignment, outputStream, onProgress
    )

    fun extractTextFromPdf(
        context: Context,
        pdfUri: Uri,
        onProgress: (Int, Int) -> Unit
    ): String = PdfBoxManipulationAndAuthoring.extractTextFromPdf(context, pdfUri, onProgress)

    fun extractTextFromPdfDetailed(
        context: Context,
        pdfUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrDocumentResult = PdfBoxManipulationAndAuthoring.extractTextFromPdfDetailed(
        context, pdfUri, config, ocrEngine, isCancelled, onProgress
    )

    fun extractTextFromImage(
        context: Context,
        imageUri: Uri,
        config: OcrConfig = OcrConfig(),
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (OcrProgress) -> Unit = {}
    ): OcrPageExtractionResult = PdfBoxManipulationAndAuthoring.extractTextFromImage(
        context, imageUri, config, ocrEngine, isCancelled, onProgress
    )

    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxManipulationAndAuthoring.convertPdfToWordDocx(context, pdfUri, outputStream, onProgress)

    fun convertPdfToWordWithReport(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        ocrEngine: OfflineOcrEngine = OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfToWordConversionReport = PdfBoxManipulationAndAuthoring.convertPdfToWordWithReport(
        context, pdfUri, outputStream, ocrEngine, onProgress
    )

    fun addPageNumbers(
        context: Context,
        pdfUri: Uri,
        position: String,
        startNumber: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxStamping.addPageNumbers(context, pdfUri, position, startNumber, outputStream, onProgress)

    fun addWatermarkToPdf(
        context: Context,
        pdfUri: Uri,
        watermarkText: String,
        opacity: Float = 0.5f,
        rotation: Float = 45f,
        fontSize: Float = 48f,
        outputStream: OutputStream,
        tiled: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxStamping.addWatermarkToPdf(
        context, pdfUri, watermarkText, opacity, rotation, fontSize, outputStream, tiled, onProgress
    )

    fun signPdf(
        context: Context,
        pdfUri: Uri,
        signatureBitmap: Bitmap,
        pageIndex: Int,
        xRatio: Float,
        yRatio: Float,
        widthRatio: Float,
        heightRatio: Float,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxStamping.signPdf(
        context, pdfUri, signatureBitmap, pageIndex, xRatio, yRatio, widthRatio, heightRatio, outputStream, onProgress
    )

    fun stampOverlayOnPdfPage(
        context: Context,
        pdfUri: Uri,
        overlayBitmap: Bitmap,
        pageIndex: Int,
        outputStream: OutputStream
    ) = PdfBoxStamping.stampOverlayOnPdfPage(context, pdfUri, overlayBitmap, pageIndex, outputStream)

    fun stampAnnotationsOnPdfPages(
        context: Context,
        pdfUri: Uri,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) = PdfBoxStamping.stampAnnotationsOnPdfPages(context, pdfUri, annotationsByPage, outputStream, onProgress)

    fun inspectPageTextBlocks(
        context: Context,
        pdfUri: Uri,
        pageNumber: Int
    ): PdfPageInspectionResult = PdfBoxDocumentEditCoordinator.inspectPage(context, pdfUri, pageNumber)

    fun exportEditedPdf(
        context: Context,
        pdfUri: Uri,
        contentOperations: List<PdfContentOperation>,
        redactions: List<PdfRedactionRegion>,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfEditExportResult = PdfBoxDocumentEditCoordinator.exportEditedPdf(
        context = context,
        pdfUri = pdfUri,
        contentOperations = contentOperations,
        redactions = redactions,
        annotationsByPage = annotationsByPage,
        outputStream = outputStream,
        onProgress = onProgress
    )

    fun compressPdf(
        context: Context,
        pdfUri: Uri,
        level: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfCompressionMetrics = PdfBoxCompressionSupport.compress(
        context = context,
        pdfUri = pdfUri,
        level = level,
        outputStream = outputStream,
        onProgress = onProgress
    )

    fun validateAndCountScannerPdfPages(pdfFile: File): Int =
        PdfBoxScannerPdfSupport.validateAndCountPdfPages(pdfFile)

    fun exportScannerA4Pdf(
        pages: List<ScannedPage>,
        outputStream: OutputStream,
        maxImageDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) = PdfBoxScannerPdfSupport.exportToA4Pdf(pages, outputStream, maxImageDimension, onProgress)
}
