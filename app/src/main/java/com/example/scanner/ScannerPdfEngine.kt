package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import com.example.PdfStroke
import com.example.ScratchOperation
import com.itextpdf.text.BaseColor
import com.itextpdf.text.Document
import com.itextpdf.text.Image
import com.itextpdf.text.PageSize
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.pdf.PdfContentByte
import com.itextpdf.text.pdf.PdfGState
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfWriter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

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
 * - Combines scanned images and imported PDF pages cleanly in arbitrary order.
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
    fun validateAndCountPdfPages(pdfFile: File): Int {
        if (!pdfFile.isFile || pdfFile.length() <= 0L) {
            throw IllegalArgumentException("The selected PDF file is empty or unreadable.")
        }
        return try {
            FileInputStream(pdfFile).use { input ->
                val reader = PdfReader(input)
                try {
                    val count = reader.numberOfPages
                    if (count <= 0) {
                        throw IllegalArgumentException("The selected PDF contains no pages.")
                    }
                    count
                } finally {
                    reader.close()
                }
            }
        } catch (e: BadPasswordException) {
            throw IllegalArgumentException("This PDF is password-protected. Unlock it first using Flipp's Unlock PDF tool.", e)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("The selected PDF file appears corrupted or unsupported.", e)
        }
    }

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
        require(pages.isNotEmpty()) { "Add at least one page before exporting a PDF." }

        val bufferedOut = outputStream.buffered()
        val document = Document(PageSize.A4, A4_MARGIN_PT, A4_MARGIN_PT, A4_MARGIN_PT, A4_MARGIN_PT)
        val writer = PdfWriter.getInstance(document, bufferedOut)
        document.open()

        val importedReaders = mutableMapOf<String, PdfReader>()
        try {
            val total = pages.size
            pages.forEachIndexed { index, page ->
                document.setPageSize(PageSize.A4)
                document.newPage()
                val cb = writer.directContent

                val fittedRect: FittedRect = if (
                    page.source is ScannedPageSource.ImportedPdfPage &&
                    !page.requiresImageRasterization
                ) {
                    drawVectorImportedPdfPage(
                        writer = writer,
                        cb = cb,
                        source = page.source,
                        rotationDegrees = page.normalizedRotation,
                        readerCache = importedReaders
                    )
                } else {
                    drawRasterizedPageOnA4(
                        cb = cb,
                        page = page,
                        maxImageDimension = maxImageDimension
                    )
                }

                if (page.annotations.hasAnnotations) {
                    drawVectorAnnotations(
                        cb = cb,
                        rect = fittedRect,
                        strokes = page.annotations.strokes
                    )
                }

                onProgress(index + 1, total)
            }
            document.close()
            writer.close()
        } catch (t: Throwable) {
            try {
                if (document.isOpen) document.close()
            } catch (_: Throwable) {
            }
            try {
                writer.close()
            } catch (_: Throwable) {
            }
            throw t
        } finally {
            importedReaders.values.forEach { reader ->
                try {
                    reader.close()
                } catch (_: Exception) {
                }
            }
        }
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

    private fun drawVectorImportedPdfPage(
        writer: PdfWriter,
        cb: PdfContentByte,
        source: ScannedPageSource.ImportedPdfPage,
        rotationDegrees: Int,
        readerCache: MutableMap<String, PdfReader>
    ): FittedRect {
        val reader = readerCache.getOrPut(source.pdfFile.absolutePath) {
            PdfReader(source.pdfFile.absolutePath)
        }
        val pageNumber = source.pageIndex + 1
        require(pageNumber in 1..reader.numberOfPages) {
            "Imported PDF page $pageNumber is out of bounds."
        }
        val imported = writer.getImportedPage(reader, pageNumber)
        val srcBox = reader.getPageSizeWithRotation(pageNumber)
        val totalRotation = ((rotationDegrees % 360) + 360) % 360
        val swap = totalRotation == 90 || totalRotation == 270
        val effectiveW = if (swap) srcBox.height else srcBox.width
        val effectiveH = if (swap) srcBox.width else srcBox.height

        val fitted = fitContentToA4(effectiveW, effectiveH)
        val scale = min(fitted.width / effectiveW, fitted.height / effectiveH)

        // Transform template around its center and place centered inside the fitted A4 box
        val centerDstX = fitted.left + fitted.width / 2f
        val centerDstY = fitted.bottom + fitted.height / 2f
        val radians = Math.toRadians((-totalRotation).toDouble())
        val cosA = (cos(radians) * scale).toFloat()
        val sinA = (sin(radians) * scale).toFloat()

        val srcCenterX = imported.width / 2f
        val srcCenterY = imported.height / 2f
        val tx = centerDstX - (cosA * srcCenterX - sinA * srcCenterY)
        val ty = centerDstY - (sinA * srcCenterX + cosA * srcCenterY)

        cb.saveState()
        cb.rectangle(fitted.left, fitted.bottom, fitted.width, fitted.height)
        cb.clip()
        cb.newPath()
        cb.addTemplate(imported, cosA, sinA, -sinA, cosA, tx, ty)
        cb.restoreState()
        return fitted
    }

    private fun drawRasterizedPageOnA4(
        cb: PdfContentByte,
        page: ScannedPage,
        maxImageDimension: Int
    ): FittedRect {
        val bitmap = DocumentImageProcessor.renderProcessedPage(page, maxImageDimension)
            ?: throw IOException("Unable to decode scanned page '${page.sourceLabel}'.")
        val fitted = fitContentToA4(bitmap.width.toFloat(), bitmap.height.toFloat())
        val imageBytes = ByteArrayOutputStream()
        try {
            val isLosslessBw = page.adjustments.preset == EnhancementPreset.BLACK_WHITE
            if (isLosslessBw) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, imageBytes)
            } else {
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, imageBytes)
            }
        } finally {
            bitmap.recycle()
        }

        val pdfImage = Image.getInstance(imageBytes.toByteArray())
        pdfImage.scaleAbsolute(fitted.width, fitted.height)
        pdfImage.setAbsolutePosition(fitted.left, fitted.bottom)
        cb.addImage(pdfImage)
        return fitted
    }

    private fun drawVectorAnnotations(
        cb: PdfContentByte,
        rect: FittedRect,
        strokes: List<PdfStroke>
    ) {
        cb.saveState()
        cb.rectangle(rect.left, rect.bottom, rect.width, rect.height)
        cb.clip()
        cb.newPath()

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val color = stroke.colorArgb
            val baseColor = BaseColor(Color.red(color), Color.green(color), Color.blue(color))
            val alpha = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
            val widthPt = (stroke.width * rect.width).coerceAtLeast(0.5f)

            cb.saveState()
            cb.setGState(PdfGState().apply {
                setStrokeOpacity(alpha)
                setFillOpacity(alpha)
            })
            cb.setColorStroke(baseColor)
            cb.setColorFill(baseColor)
            cb.setLineWidth(widthPt)
            cb.setLineCap(PdfContentByte.LINE_CAP_ROUND)
            cb.setLineJoin(PdfContentByte.LINE_JOIN_ROUND)

            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                val px = rect.left + p.x * rect.width
                val py = rect.bottom + (1f - p.y) * rect.height
                cb.circle(px, py, widthPt / 2f)
                cb.fill()
            } else {
                val first = stroke.points.first()
                cb.moveTo(
                    rect.left + first.x * rect.width,
                    rect.bottom + (1f - first.y) * rect.height
                )
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    cb.lineTo(
                        rect.left + p.x * rect.width,
                        rect.bottom + (1f - p.y) * rect.height
                    )
                }
                cb.stroke()
            }
            cb.restoreState()
        }

        cb.restoreState()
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
