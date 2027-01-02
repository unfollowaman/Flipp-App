package com.example

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.example.pdfengine.PdfBoxDocumentEngine
import kotlinx.coroutines.CancellationException
import java.io.Closeable
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream

data class ConvertedPageResult(
    val pageIndex: Int,
    val filename: String,
    val file: ScratchArtifact,
    val bitmap: Bitmap?
)

class ConversionResult(
    val pages: List<ConvertedPageResult>,
    val zipFile: ScratchArtifact
) : Closeable {
    private var closed = false

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        pages.forEach { page ->
            page.file.close()
            page.bitmap?.recycle()
        }
        zipFile.close()
    }
}

/**
 * Application-facing PDF utility facade backed by [PdfBoxDocumentEngine] (PdfBox-Android +
 * Bouncy Castle 1.87) and Android [PdfRenderer].
 */
object PdfUtils {

    private const val IO_COPY_BUFFER_BYTES = 64 * 1024

    private fun checkNotInterrupted() {
        if (Thread.currentThread().isInterrupted) {
            throw CancellationException("PDF operation interrupted")
        }
    }

    private fun copyStreamInterruptibly(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(IO_COPY_BUFFER_BYTES)
        while (true) {
            checkNotInterrupted()
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    /**
     * Provides a seekable [File] backed either by a local `file://` path directly or by a temporary
     * scratch file inside [ScratchFileManager], guaranteeing deterministic cleanup on exit/failure.
     */
    internal inline fun <T> withSeekablePdfFile(
        context: Context,
        pdfUri: Uri,
        block: (File) -> T
    ): T {
        checkNotInterrupted()
        if (ContentResolver.SCHEME_FILE.equals(pdfUri.scheme, ignoreCase = true)) {
            val path = pdfUri.path
            if (!path.isNullOrBlank()) {
                val localFile = File(path)
                if (localFile.isFile) {
                    return block(localFile)
                }
            }
        }
        val inputStream = context.contentResolver.openInputStream(pdfUri)
            ?: throw FileNotFoundException("Failed to open input stream: $pdfUri")
        val operation = ScratchFileManager.beginOperation(context.cacheDir)
        try {
            val staged = operation.createTempFile("pdf_stage_", ".pdf")
            inputStream.use { input ->
                operation.openOutputStream(staged).use { output ->
                    copyStreamInterruptibly(input, output)
                }
            }
            return block(staged)
        } finally {
            operation.close()
        }
    }

    /**
     * Renders all pages of a PDF to a ZIP output stream using pipelined rendering + encoding.
     */
    fun convertPdfToPngZip(
        context: Context,
        pdfUri: Uri,
        scale: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit
    ) {
        PdfFastImageExporter.exportToZipStream(
            context = context,
            pdfUri = pdfUri,
            format = "PNG",
            scale = scale,
            pageRange = null,
            outputStream = outputStream,
            entryNameProvider = { pageIndex -> "page_${pageIndex + 1}.png" },
            allowEmptyDocument = true,
            onProgress = onProgress
        )
    }

    /**
     * Gets total page count of a PDF using Android PdfRenderer.
     */
    fun getPdfPageCount(context: Context, pdfUri: Uri): Int {
        val contentResolver = context.contentResolver
        return contentResolver.openFileDescriptor(pdfUri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                renderer.pageCount
            }
        } ?: 0
    }

    /**
     * Strictly validates that [pdfUri] is a readable, unencrypted PDF with at least 1 page.
     */
    fun validateUnencryptedPdfAndCountPages(context: Context, pdfUri: Uri): Int =
        PdfBoxDocumentEngine.validateUnencryptedPdfAndCountPages(context, pdfUri)

    /**
     * Combines multiple images into a single PDF.
     */
    fun combineImagesToPdf(
        context: Context,
        imageUris: List<Uri>,
        pageSizeOption: String,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        orientation: String = "PORTRAIT"
    ) {
        PdfBoxDocumentEngine.combineImagesToPdf(
            context = context,
            imageUris = imageUris,
            pageSizeOption = pageSizeOption,
            outputStream = outputStream,
            onProgress = onProgress,
            orientation = orientation
        )
    }

    /**
     * Merges multiple PDF files into one.
     */
    fun mergePdfs(
        context: Context,
        pdfUris: List<Uri>,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.mergePdfs(
            context = context,
            pdfUris = pdfUris,
            outputStream = outputStream,
            onProgress = onProgress,
            onStageProgress = onStageProgress
        )
    }

    /**
     * Extracts a page range from a PDF.
     */
    fun splitPdf(
        context: Context,
        pdfUri: Uri,
        startPage: Int,
        endPage: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.splitPdf(
            context = context,
            pdfUri = pdfUri,
            startPage = startPage,
            endPage = endPage,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Encrypts a PDF file using AES-256 Revision 6 password protection.
     */
    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.protectPdf(
            context = context,
            pdfUri = pdfUri,
            password = password,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    fun protectPdf(
        context: Context,
        pdfUri: Uri,
        credential: com.example.pdfengine.PilotPasswordCredential,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.protectPdf(
            context = context,
            pdfUri = pdfUri,
            credential = credential,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Stamps sequential page numbers onto an existing PDF.
     */
    fun addPageNumbers(
        context: Context,
        pdfUri: Uri,
        position: String,
        startNumber: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.addPageNumbers(
            context = context,
            pdfUri = pdfUri,
            position = position,
            startNumber = startNumber,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Converts text to a PDF file.
     */
    fun textToPdf(
        context: Context,
        text: String,
        pageSizeOption: String,
        fontSize: Float,
        margin: Float,
        alignment: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.textToPdf(
            context = context,
            text = text,
            pageSizeOption = pageSizeOption,
            fontSize = fontSize,
            margin = margin,
            alignment = alignment,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Extracts text from a PDF file.
     */
    fun extractTextFromPdf(
        context: Context,
        pdfUri: Uri,
        onProgress: (Int, Int) -> Unit
    ): String = PdfBoxDocumentEngine.extractTextFromPdf(
        context = context,
        pdfUri = pdfUri,
        onProgress = onProgress
    )

    fun extractTextFromPdfDetailed(
        context: Context,
        pdfUri: Uri,
        config: com.example.ocr.OcrConfig = com.example.ocr.OcrConfig(),
        ocrEngine: com.example.ocr.OfflineOcrEngine = com.example.ocr.OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (com.example.ocr.OcrProgress) -> Unit = {}
    ): com.example.ocr.OcrDocumentResult = PdfBoxDocumentEngine.extractTextFromPdfDetailed(
        context = context,
        pdfUri = pdfUri,
        config = config,
        ocrEngine = ocrEngine,
        isCancelled = isCancelled,
        onProgress = onProgress
    )

    fun extractTextFromImage(
        context: Context,
        imageUri: Uri,
        config: com.example.ocr.OcrConfig = com.example.ocr.OcrConfig(),
        ocrEngine: com.example.ocr.OfflineOcrEngine = com.example.ocr.OfflineOcrRegistry.getOrInitialize(context),
        isCancelled: () -> Boolean = { false },
        onProgress: (com.example.ocr.OcrProgress) -> Unit = {}
    ): com.example.ocr.OcrPageExtractionResult = PdfBoxDocumentEngine.extractTextFromImage(
        context = context,
        imageUri = imageUri,
        config = config,
        ocrEngine = ocrEngine,
        isCancelled = isCancelled,
        onProgress = onProgress
    )

    /**
     * Streams rendered PDF pages (`PNG`/`JPG`) directly into a ZIP archive without writing per-page
     * scratch files or rendering extra thumbnail bitmaps.
     */
    fun exportPdfToImagesZip(
        context: Context,
        pdfUri: Uri,
        format: String = "PNG",
        scale: Int = 2,
        outputStream: OutputStream,
        pageRange: IntRange? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        val ext = if (format.equals("JPG", ignoreCase = true) || format.equals("JPEG", ignoreCase = true)) {
            "jpg"
        } else {
            "png"
        }
        PdfFastImageExporter.exportToZipStream(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            outputStream = outputStream,
            entryNameProvider = { pageIndex ->
                String.format(java.util.Locale.US, "page-%03d.%s", pageIndex + 1, ext)
            },
            allowEmptyDocument = false,
            onProgress = onProgress
        )
    }

    /**
     * Converts PDF pages to individual image files (PNG/JPG) and compiles them into a ZIP archive.
     */
    fun convertPdfToImages(
        context: Context,
        pdfUri: Uri,
        format: String = "PNG",
        scale: Int = 2,
        pageRange: IntRange? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): ConversionResult {
        return PdfFastImageExporter.exportConversionResult(
            context = context,
            pdfUri = pdfUri,
            format = format,
            scale = scale,
            pageRange = pageRange,
            includePageArtifacts = true,
            onProgress = onProgress
        )
    }

    /**
     * Splits a PDF into multiple documents of N pages each, bundled into a ZIP file.
     */
    fun splitPdfEveryNPages(
        context: Context,
        pdfUri: Uri,
        n: Int,
        outputStream: OutputStream,
        onProgress: (Int, Int) -> Unit = { _, _ -> },
        onStageProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.splitPdfEveryNPages(
            context = context,
            pdfUri = pdfUri,
            n = n,
            outputStream = outputStream,
            onProgress = onProgress,
            onStageProgress = onStageProgress
        )
    }

    /**
     * Checks whether a PDF file is encrypted/password-protected.
     */
    fun isPdfEncrypted(context: Context, pdfUri: Uri): Boolean =
        PdfBoxDocumentEngine.isPdfEncrypted(context, pdfUri)

    /**
     * Decrypts an encrypted PDF (RC4, AES-128, AES-256 R=5/R=6) with the provided owner/single password.
     */
    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        password: String,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.unlockPdf(
            context = context,
            pdfUri = pdfUri,
            password = password,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    fun unlockPdf(
        context: Context,
        pdfUri: Uri,
        credential: com.example.pdfengine.PilotPasswordCredential?,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.unlockPdf(
            context = context,
            pdfUri = pdfUri,
            credential = credential,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Stamps a signature image onto the specified page of a PDF.
     */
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
    ) {
        PdfBoxDocumentEngine.signPdf(
            context = context,
            pdfUri = pdfUri,
            signatureBitmap = signatureBitmap,
            pageIndex = pageIndex,
            xRatio = xRatio,
            yRatio = yRatio,
            widthRatio = widthRatio,
            heightRatio = heightRatio,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Deletes specified pages from a PDF.
     */
    fun deletePdfPages(
        context: Context,
        pdfUri: Uri,
        pagesToDelete: Set<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.deletePdfPages(
            context = context,
            pdfUri = pdfUri,
            pagesToDelete = pagesToDelete,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Reorders pages in a PDF according to the given order list.
     */
    fun reorderPdfPages(
        context: Context,
        pdfUri: Uri,
        newOrder: List<Int>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.reorderPdfPages(
            context = context,
            pdfUri = pdfUri,
            newOrder = newOrder,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Compresses a PDF file using bounded-memory image XObject optimization and stream compression.
     */
    fun compressPdf(
        context: Context,
        pdfUri: Uri,
        level: String = "RECOMMENDED",
        outputStream: OutputStream
    ) {
        PdfCompressionEngine.compress(
            context = context,
            pdfUri = pdfUri,
            level = level,
            outputStream = outputStream
        )
    }

    fun compressPdfWithMetrics(
        context: Context,
        pdfUri: Uri,
        level: String = "RECOMMENDED",
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfCompressionMetrics = PdfCompressionEngine.compress(
        context = context,
        pdfUri = pdfUri,
        level = level,
        outputStream = outputStream,
        onProgress = onProgress
    )

    /**
     * Converts a PDF to an offline-compatible Word .docx document by streaming page XML directly
     * into the ZIP entry to avoid retaining giant whole-document strings in memory.
     */
    fun convertPdfToWordDocx(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.convertPdfToWordDocx(
            context = context,
            pdfUri = pdfUri,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    fun convertPdfToWordWithReport(
        context: Context,
        pdfUri: Uri,
        outputStream: OutputStream,
        ocrEngine: com.example.ocr.OfflineOcrEngine = com.example.ocr.OfflineOcrRegistry.getOrInitialize(context),
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfToWordConversionReport = PdfBoxDocumentEngine.convertPdfToWordWithReport(
        context = context,
        pdfUri = pdfUri,
        outputStream = outputStream,
        ocrEngine = ocrEngine,
        onProgress = onProgress
    )

    /**
     * Stamps a text watermark onto each page of a PDF document.
     */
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
    ) {
        PdfBoxDocumentEngine.addWatermarkToPdf(
            context = context,
            pdfUri = pdfUri,
            watermarkText = watermarkText,
            opacity = opacity,
            rotation = rotation,
            fontSize = fontSize,
            outputStream = outputStream,
            tiled = tiled,
            onProgress = onProgress
        )
    }

    /**
     * Stamps an annotation or markup overlay bitmap directly onto a page of a PDF.
     */
    fun stampOverlayOnPdfPage(
        context: Context,
        pdfUri: Uri,
        overlayBitmap: Bitmap,
        pageIndex: Int,
        outputStream: OutputStream
    ) {
        PdfBoxDocumentEngine.stampOverlayOnPdfPage(
            context = context,
            pdfUri = pdfUri,
            overlayBitmap = overlayBitmap,
            pageIndex = pageIndex,
            outputStream = outputStream
        )
    }

    /**
     * Reads the visible page box and rotation using zero-based page indexing, matching PdfRenderer.
     */
    fun getPdfPageGeometry(context: Context, pdfUri: Uri, pageIndex: Int): PdfPageGeometry =
        PdfBoxDocumentEngine.getPdfPageGeometry(context, pdfUri, pageIndex)

    /**
     * Adds page-relative vector annotations to their one-based PDF pages while leaving existing page content intact.
     * Empty annotation maps copy the source bytes unchanged.
     */
    fun stampAnnotationsOnPdfPages(
        context: Context,
        pdfUri: Uri,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.stampAnnotationsOnPdfPages(
            context = context,
            pdfUri = pdfUri,
            annotationsByPage = annotationsByPage,
            outputStream = outputStream,
            onProgress = onProgress
        )
    }

    /**
     * Inspects a single 1-based PDF page lazily for editable native text blocks and scan/image diagnostics.
     */
    fun inspectPageTextBlocks(
        context: Context,
        pdfUri: Uri,
        pageNumber: Int
    ): PdfPageInspectionResult = PdfBoxDocumentEngine.inspectPageTextBlocks(context, pdfUri, pageNumber)

    /**
     * Applies genuine PDF content edits (text replacement, deletion, native insertion), permanent
     * redactions (glyph + raster pixel + annotation + metadata removal), and vector annotations
     * into a new output PDF.
     */
    fun exportEditedPdf(
        context: Context,
        pdfUri: Uri,
        contentOperations: List<PdfContentOperation>,
        redactions: List<PdfRedactionRegion>,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfEditExportResult = PdfBoxDocumentEngine.exportEditedPdf(
        context = context,
        pdfUri = pdfUri,
        contentOperations = contentOperations,
        redactions = redactions,
        annotationsByPage = annotationsByPage,
        outputStream = outputStream,
        onProgress = onProgress
    )
}
