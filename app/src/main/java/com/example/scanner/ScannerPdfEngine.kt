package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.example.PdfStroke
import com.example.ScratchOperation
import com.example.pdfengine.PdfBoxDocumentEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

/**
 * Result of exporting individual scanned pages as JPG or PNG files inside an active scratch operation.
 */
data class ExportedImagePage(
    val pageNumber: Int,
    val fileName: String,
    val file: File,
    val mimeType: String
)

/**
 * Offline PDF & image export engine for the Flipp PDF Scanner.
 * - Uses fixed A4 page dimensions (595 x 842 pt) with aspect-ratio-preserving fit.
 * - Combines scanned images and imported PDF pages cleanly in arbitrary order via [PdfBoxDocumentEngine].
 * - Renders vector freehand pen annotations accurately on top of each page.
 */
object ScannerPdfEngine {

    const val A4_WIDTH_PT = 595f
    const val A4_HEIGHT_PT = 842f
    const val A4_MARGIN_PT = 24f

    /**
     * Generates sequential default document names such as "Scan_001", "Scan_002".
     */
    fun defaultBaseName(sequenceNumber: Int): String {
        val safeSeq = sequenceNumber.coerceAtLeast(1)
        return String.format(Locale.US, "Scan_%03d", safeSeq)
    }

    /**
     * Sanitizes a user-provided filename and ensures the requested extension is appended cleanly.
     */
    fun buildExportFileName(rawName: String, extension: String): String {
        val ext = extension.trim().trimStart('.').lowercase(Locale.US).ifEmpty { "pdf" }
        val stripped = rawName.trim()
            .replace(Regex("\\.(pdf|jpg|jpeg|png|zip)$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[^A-Za-z0-9._\\- ]"), "_")
            .replace(Regex("\\s+"), "_")
            .trim('_', '.', ' ')
        val base = if (stripped.isEmpty()) defaultBaseName(1) else stripped.take(80)
        return "$base.$ext"
    }

    /**
     * Computes the aspect-ratio-preserving destination rectangle (left, bottom, width, height) in PDF
     * points inside a fixed A4 page with uniform margins. Never stretches or distorts proportions.
     */
    data class FittedRect(
        val left: Float,
        val bottom: Float,
        val width: Float,
        val height: Float
    )

    fun fitContentToA4(
        contentWidth: Float,
        contentHeight: Float,
        marginPt: Float = A4_MARGIN_PT
    ): FittedRect {
        require(contentWidth > 0f && contentHeight > 0f) { "Content dimensions must be positive" }
        val maxW = (A4_WIDTH_PT - marginPt * 2f).coerceAtLeast(1f)
        val maxH = (A4_HEIGHT_PT - marginPt * 2f).coerceAtLeast(1f)
        val scale = min(maxW / contentWidth, maxH / contentHeight)
        val drawW = contentWidth * scale
        val drawH = contentHeight * scale
        val left = (A4_WIDTH_PT - drawW) / 2f
        val bottom = (A4_HEIGHT_PT - drawH) / 2f
        return FittedRect(left = left, bottom = bottom, width = drawW, height = drawH)
    }

    /**
     * Validates an imported PDF file on disk and returns its page count.
     * Throws descriptive [IllegalArgumentException] for encrypted, empty, or corrupted PDFs.
     */
    fun validateAndCountPdfPages(pdfFile: File): Int =
        PdfBoxDocumentEngine.validateAndCountScannerPdfPages(pdfFile)

    /**
     * Copies a SAF Uri stream safely into an operation-owned scratch file.
     */
    fun copyUriToScratchFile(
        context: Context,
        uri: Uri,
        operation: ScratchOperation,
        prefix: String,
        suffix: String
    ): File {
        val target = operation.createTempFile(prefix, suffix)
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Unable to open the selected file.")
        input.use { src ->
            operation.openOutputStream(target).use { dst ->
                val copied = src.copyTo(dst)
                if (copied <= 0L) {
                    throw IOException("The selected file is empty.")
                }
            }
        }
        return target
    }

    /**
     * Generates a fixed-A4 PDF combining all [pages] (scanned images and/or imported PDF pages)
     * in their exact current order, preserving aspect ratios and stamping vector freehand annotations.
     */
    fun exportToA4Pdf(
        pages: List<ScannedPage>,
        outputStream: OutputStream,
        maxImageDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        PdfBoxDocumentEngine.exportScannerA4Pdf(
            pages = pages,
            outputStream = outputStream,
            maxImageDimension = maxImageDimension,
            onProgress = onProgress
        )
    }

    /**
     * Foundation for Searchable PDF export in PDF Scanner (Problem 3 Goal #4):
     * computes invisible text-layer geometry in A4 PDF points from each processed [ScannedPage]
     * using Flipp's shared offline OCR pipeline (`OcrRepository` + `PdfBoxSearchableTextOverlay`).
     */
    suspend fun buildSearchableTextLayers(
        context: Context,
        pages: List<ScannedPage>,
        config: com.example.ocr.OcrConfig = com.example.ocr.OcrConfig(),
        maxImageDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION,
        computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): List<com.example.ocr.SearchablePdfPageLayer> {
        val layers = mutableListOf<com.example.ocr.SearchablePdfPageLayer>()
        val total = pages.size.coerceAtLeast(1)
        pages.forEachIndexed { index, page ->
            if (Thread.currentThread().isInterrupted) {
                throw java.io.InterruptedIOException("Scanner OCR interrupted")
            }
            val bitmap = DocumentImageProcessor.renderProcessedPage(page, maxImageDimension)
            if (bitmap == null) {
                onProgress(index + 1, total)
                return@forEachIndexed
            }
            try {
                val fitted = fitContentToA4(bitmap.width.toFloat(), bitmap.height.toFloat())
                val layer = com.example.ocr.OcrRepository.buildSearchableLayerForBitmap(
                    context = context,
                    pageNumber = index + 1,
                    bitmap = bitmap,
                    pageWidthPt = fitted.width,
                    pageHeightPt = fitted.height,
                    config = config,
                    computeDispatcher = computeDispatcher
                )
                if (layer != null) {
                    val mapped = layer.lines.map { line ->
                        val normX = ((fitted.left + line.bounds.left * fitted.width) / A4_WIDTH_PT).coerceIn(0f, 1f)
                        val normR = ((fitted.left + line.bounds.right * fitted.width) / A4_WIDTH_PT).coerceIn(normX, 1f)
                        val topY = A4_HEIGHT_PT - (fitted.bottom + fitted.height)
                        val normY = ((topY + line.bounds.top * fitted.height) / A4_HEIGHT_PT).coerceIn(0f, 1f)
                        val normB = ((topY + line.bounds.bottom * fitted.height) / A4_HEIGHT_PT).coerceIn(normY, 1f)
                        line.copy(bounds = com.example.ocr.OcrNormalizedBox(normX, normY, normR, normB))
                    }
                    layers.add(
                        com.example.ocr.SearchablePdfPageLayer(
                            pageNumber = index + 1,
                            pageWidthPt = A4_WIDTH_PT,
                            pageHeightPt = A4_HEIGHT_PT,
                            lines = mapped,
                            averageConfidence = layer.averageConfidence
                        )
                    )
                }
            } finally {
                bitmap.recycle()
            }
            onProgress(index + 1, total)
        }
        return layers
    }

    fun applySearchableTextLayersToPdf(
        sourcePdf: File,
        destinationPdf: File,
        layers: List<com.example.ocr.SearchablePdfPageLayer>
    ) {
        com.example.pdfengine.PdfBoxScannerPdfSupport.applySearchableTextLayersToPdf(
            sourcePdf = sourcePdf,
            destinationPdf = destinationPdf,
            layers = layers
        )
    }

    /**
     * Renders a single [ScannedPage] with all edits and freehand annotations baked onto a Bitmap,
     * suitable for JPG/PNG export or sharing.
     */
    fun renderAnnotatedExportBitmap(
        page: ScannedPage,
        maxDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION
    ): Bitmap {
        val base = DocumentImageProcessor.renderProcessedPage(page, maxDimension)
            ?: throw IOException("Unable to process page '${page.sourceLabel}' for image export.")
        if (!page.annotations.hasAnnotations) return base

        val mutable = if (base.isMutable) {
            base
        } else {
            val copy = base.copy(Bitmap.Config.ARGB_8888, true)
            base.recycle()
            copy
        }
        drawAnnotationsOnBitmap(mutable, page.annotations.strokes)
        return mutable
    }

    /**
     * Exports a single [ScannedPage] to [outputStream] in JPG or PNG format.
     */
    fun exportSinglePageImage(
        page: ScannedPage,
        format: ScannerExportFormat,
        outputStream: OutputStream,
        maxDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION
    ) {
        require(format == ScannerExportFormat.JPG || format == ScannerExportFormat.PNG) {
            "Expected JPG or PNG format for image export."
        }
        val bitmap = renderAnnotatedExportBitmap(page, maxDimension)
        try {
            val compressFormat = if (format == ScannerExportFormat.PNG) {
                Bitmap.CompressFormat.PNG
            } else {
                Bitmap.CompressFormat.JPEG
            }
            val quality = if (format == ScannerExportFormat.PNG) 100 else 92
            val buffered = outputStream.buffered()
            bitmap.compress(compressFormat, quality, buffered)
            buffered.flush()
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * Exports all [pages] as individual JPG or PNG files inside [operation], returning metadata for
     * multi-file sharing or individual saving.
     */
    fun exportPagesToImageFiles(
        pages: List<ScannedPage>,
        baseName: String,
        format: ScannerExportFormat,
        operation: ScratchOperation,
        maxDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): List<ExportedImagePage> {
        require(pages.isNotEmpty()) { "Add at least one page before exporting images." }
        require(format == ScannerExportFormat.JPG || format == ScannerExportFormat.PNG) {
            "Expected JPG or PNG format for image export."
        }
        val safeBase = buildExportFileName(baseName, format.extension).substringBeforeLast('.')
        val results = mutableListOf<ExportedImagePage>()
        pages.forEachIndexed { index, page ->
            val pageNum = index + 1
            val fileName = if (pages.size == 1) {
                "$safeBase.${format.extension}"
            } else {
                String.format(Locale.US, "%s_page_%02d.%s", safeBase, pageNum, format.extension)
            }
            val file = operation.createTempFile("scan_img_${pageNum}_", ".${format.extension}")
            operation.openOutputStream(file).use { out ->
                exportSinglePageImage(page, format, out, maxDimension)
            }
            results.add(
                ExportedImagePage(
                    pageNumber = pageNum,
                    fileName = fileName,
                    file = file,
                    mimeType = format.mimeType
                )
            )
            onProgress(pageNum, pages.size)
        }
        return results
    }

    /**
     * Packages multiple exported image files into a single ZIP archive (using NO_COMPRESSION since
     * JPG/PNG payloads are already compressed) for single-step SAF Save to Device.
     */
    fun packageImagesToZip(
        exportedImages: List<ExportedImagePage>,
        outputStream: OutputStream
    ) {
        require(exportedImages.isNotEmpty()) { "No images available to package." }
        ZipOutputStream(outputStream.buffered()).use { zipOut ->
            zipOut.setLevel(Deflater.NO_COMPRESSION)
            exportedImages.forEach { entry ->
                zipOut.putNextEntry(ZipEntry(entry.fileName))
                FileInputStream(entry.file).use { input ->
                    input.copyTo(zipOut)
                }
                zipOut.closeEntry()
            }
            zipOut.finish()
        }
    }

    private fun drawAnnotationsOnBitmap(bitmap: Bitmap, strokes: List<PdfStroke>) {
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val strokePx = (stroke.width * w).coerceAtLeast(1.5f)
            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                dotPaint.color = stroke.colorArgb
                canvas.drawCircle(p.x * w, p.y * h, strokePx / 2f, dotPaint)
            } else {
                paint.color = stroke.colorArgb
                paint.strokeWidth = strokePx
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.x * w, first.y * h)
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    path.lineTo(p.x * w, p.y * h)
                }
                canvas.drawPath(path, paint)
            }
        }
    }
}
