package com.example.pdfengine

import android.graphics.Bitmap
import android.graphics.Color
import com.example.PdfStroke
import com.example.scanner.DocumentImageProcessor
import com.example.scanner.EnhancementPreset
import com.example.scanner.ScannedPage
import com.example.scanner.ScannedPageSource
import com.example.scanner.ScannerPdfEngine
import com.tom_roush.harmony.awt.geom.AffineTransform
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.File
import java.io.IOException
import java.io.OutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * PdfBox-Android implementation of Flipp's Document Scanner PDF validation and A4 vector export.
 */
internal object PdfBoxScannerPdfSupport {

    fun validateAndCountPdfPages(pdfFile: File): Int {
        if (!pdfFile.isFile || pdfFile.length() <= 0L) {
            throw IllegalArgumentException("The selected PDF file is empty or unreadable.")
        }
        return try {
            val doc = PdfBoxEngineRuntime.runWithJpxCodecGuard {
                PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly())
            }
            doc.use { loaded ->
                if (loaded.isEncrypted) {
                    throw IllegalArgumentException(
                        "This PDF is password-protected. Unlock it first using Flipp's Unlock PDF tool."
                    )
                }
                val count = loaded.numberOfPages
                if (count <= 0) {
                    throw IllegalArgumentException("The selected PDF contains no pages.")
                }
                count
            }
        } catch (e: InvalidPasswordException) {
            throw IllegalArgumentException(
                "This PDF is password-protected. Unlock it first using Flipp's Unlock PDF tool.",
                e
            )
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("The selected PDF file appears corrupted or unsupported.", e)
        }
    }

    fun exportToA4Pdf(
        pages: List<ScannedPage>,
        outputStream: OutputStream,
        maxImageDimension: Int = DocumentImageProcessor.EXPORT_MAX_DIMENSION,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ) {
        require(pages.isNotEmpty()) { "Add at least one page before exporting a PDF." }
        PdfBoxEngineRuntime.checkNotInterrupted("Scanner PDF export interrupted")

        val a4Rect = PDRectangle(ScannerPdfEngine.A4_WIDTH_PT, ScannerPdfEngine.A4_HEIGHT_PT)
        val importedDocs = mutableMapOf<String, PDDocument>()
        val stagedFile = File.createTempFile("flipp_scan_pdf_", ".pdf")

        try {
            PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { dstDoc ->
                val layerUtility = LayerUtility(dstDoc)
                try {
                    val total = pages.size
                    pages.forEachIndexed { index, scannedPage ->
                        PdfBoxEngineRuntime.checkNotInterrupted("Scanner PDF export interrupted")
                        val pdPage = PDPage(a4Rect)
                        dstDoc.addPage(pdPage)

                        PDPageContentStream(dstDoc, pdPage).use { cs ->
                            val fittedRect = if (
                                scannedPage.source is ScannedPageSource.ImportedPdfPage &&
                                !scannedPage.requiresImageRasterization
                            ) {
                                drawVectorImportedPdfPage(
                                    layerUtility = layerUtility,
                                    cs = cs,
                                    source = scannedPage.source,
                                    rotationDegrees = scannedPage.normalizedRotation,
                                    docCache = importedDocs
                                )
                            } else {
                                drawRasterizedPageOnA4(
                                    dstDoc = dstDoc,
                                    cs = cs,
                                    page = scannedPage,
                                    maxImageDimension = maxImageDimension
                                )
                            }

                            if (scannedPage.annotations.hasAnnotations) {
                                drawVectorAnnotations(
                                    cs = cs,
                                    rect = fittedRect,
                                    strokes = scannedPage.annotations.strokes
                                )
                            }
                        }
                        onProgress(index + 1, total)
                    }

                    PdfBoxEngineRuntime.checkNotInterrupted("Scanner PDF export interrupted")
                    PdfBoxEngineRuntime.runWithJpxCodecGuard {
                        dstDoc.save(stagedFile)
                    }
                } finally {
                    importedDocs.values.forEach { srcDoc ->
                        try {
                            srcDoc.close()
                        } catch (_: Exception) {
                        }
                    }
                }
            }

            PdfBoxEngineRuntime.checkNotInterrupted("Scanner PDF export interrupted")
            stagedFile.inputStream().use { input ->
                val bufferedOut = outputStream.buffered()
                PdfBoxEngineRuntime.copyStreamInterruptibly(input, bufferedOut)
                bufferedOut.flush()
            }
        } finally {
            if (stagedFile.exists()) {
                stagedFile.delete()
            }
        }
    }

    fun applySearchableTextLayersToPdf(
        sourcePdf: File,
        destinationPdf: File,
        layers: List<com.example.ocr.SearchablePdfPageLayer>
    ) {
        PdfBoxEngineRuntime.checkNotInterrupted("Searchable PDF overlay interrupted")
        if (layers.isEmpty()) {
            sourcePdf.copyTo(destinationPdf, overwrite = true)
            return
        }
        val stagedFile = File.createTempFile("flipp_scan_ocr_", ".pdf", destinationPdf.parentFile)
        try {
            PdfBoxEngineRuntime.runWithJpxCodecGuard {
                PDDocument.load(sourcePdf, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    layers.forEach { layer ->
                        PdfBoxEngineRuntime.checkNotInterrupted("Searchable PDF overlay interrupted")
                        val pageIdx = layer.pageNumber - 1
                        if (pageIdx in 0 until doc.numberOfPages && layer.lines.isNotEmpty()) {
                            com.example.ocr.PdfBoxSearchableTextOverlay.appendInvisibleTextLayer(
                                document = doc,
                                page = doc.getPage(pageIdx),
                                layer = layer
                            )
                        }
                    }
                    PdfBoxEngineRuntime.checkNotInterrupted("Searchable PDF overlay interrupted")
                    doc.save(stagedFile)
                }
            }
            if (!stagedFile.renameTo(destinationPdf)) {
                stagedFile.copyTo(destinationPdf, overwrite = true)
                stagedFile.delete()
            }
        } finally {
            if (stagedFile.exists()) {
                stagedFile.delete()
            }
        }
    }

    private fun drawVectorImportedPdfPage(
        layerUtility: LayerUtility,
        cs: PDPageContentStream,
        source: ScannedPageSource.ImportedPdfPage,
        rotationDegrees: Int,
        docCache: MutableMap<String, PDDocument>
    ): ScannerPdfEngine.FittedRect {
        val srcDoc = docCache.getOrPut(source.pdfFile.absolutePath) {
            PdfBoxEngineRuntime.runWithJpxCodecGuard {
                PDDocument.load(source.pdfFile, MemoryUsageSetting.setupTempFileOnly())
            }
        }
        require(source.pageIndex in 0 until srcDoc.numberOfPages) {
            "Imported PDF page ${source.pageIndex + 1} is out of bounds."
        }
        val srcPage = srcDoc.getPage(source.pageIndex)
        val srcBox = srcPage.cropBox ?: srcPage.mediaBox
        val totalRotation = (((srcPage.rotation + rotationDegrees) % 360) + 360) % 360
        val swap = totalRotation == 90 || totalRotation == 270
        val effectiveW = if (swap) srcBox.height else srcBox.width
        val effectiveH = if (swap) srcBox.width else srcBox.height

        val fitted = ScannerPdfEngine.fitContentToA4(effectiveW, effectiveH)
        val scale = min(fitted.width / effectiveW, fitted.height / effectiveH)

        val form = PdfBoxEngineRuntime.runWithJpxCodecGuard {
            layerUtility.importPageAsForm(srcDoc, srcPage)
        }
        // Clear PDFBox's internal non-uniform squash matrix on rotated pages so BBox retains exact source proportions.
        form.setMatrix(AffineTransform())

        val centerDstX = fitted.left + fitted.width / 2f
        val centerDstY = fitted.bottom + fitted.height / 2f
        val radians = Math.toRadians((-totalRotation).toDouble())
        val cosA = (cos(radians) * scale).toFloat()
        val sinA = (sin(radians) * scale).toFloat()

        val srcCenterX = (srcBox.lowerLeftX + srcBox.upperRightX) / 2f
        val srcCenterY = (srcBox.lowerLeftY + srcBox.upperRightY) / 2f
        val tx = centerDstX - (cosA * srcCenterX - sinA * srcCenterY)
        val ty = centerDstY - (sinA * srcCenterX + cosA * srcCenterY)

        cs.saveGraphicsState()
        cs.addRect(fitted.left, fitted.bottom, fitted.width, fitted.height)
        cs.clip()
        cs.transform(Matrix(cosA, sinA, -sinA, cosA, tx, ty))
        cs.drawForm(form)
        cs.restoreGraphicsState()
        return fitted
    }

    private fun drawRasterizedPageOnA4(
        dstDoc: PDDocument,
        cs: PDPageContentStream,
        page: ScannedPage,
        maxImageDimension: Int
    ): ScannerPdfEngine.FittedRect {
        val bitmap = DocumentImageProcessor.renderProcessedPage(page, maxImageDimension)
            ?: throw IOException("Unable to decode scanned page '${page.sourceLabel}'.")
        return try {
            val fitted = ScannerPdfEngine.fitContentToA4(bitmap.width.toFloat(), bitmap.height.toFloat())
            val isLosslessBw = page.adjustments.preset == EnhancementPreset.BLACK_WHITE
            val pdImage = if (isLosslessBw) {
                LosslessFactory.createFromImage(dstDoc, bitmap)
            } else {
                JPEGFactory.createFromImage(dstDoc, bitmap, 0.90f)
            }
            cs.drawImage(pdImage, fitted.left, fitted.bottom, fitted.width, fitted.height)
            fitted
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawVectorAnnotations(
        cs: PDPageContentStream,
        rect: ScannerPdfEngine.FittedRect,
        strokes: List<PdfStroke>
    ) {
        cs.saveGraphicsState()
        cs.addRect(rect.left, rect.bottom, rect.width, rect.height)
        cs.clip()

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val color = stroke.colorArgb
            val r = Color.red(color) / 255f
            val g = Color.green(color) / 255f
            val b = Color.blue(color) / 255f
            val alpha = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
            val widthPt = (stroke.width * rect.width).coerceAtLeast(0.5f)
            val gState = PDExtendedGraphicsState().apply {
                strokingAlphaConstant = alpha
                nonStrokingAlphaConstant = alpha
            }

            cs.saveGraphicsState()
            cs.setGraphicsStateParameters(gState)
            cs.setStrokingColor(r, g, b)
            cs.setNonStrokingColor(r, g, b)
            cs.setLineWidth(widthPt)
            cs.setLineCapStyle(1)
            cs.setLineJoinStyle(1)

            if (stroke.points.size == 1) {
                val p = stroke.points.first()
                val px = rect.left + p.x * rect.width
                val py = rect.bottom + (1f - p.y) * rect.height
                val rad = widthPt / 2f
                val k = 0.55228475f * rad
                cs.moveTo(px + rad, py)
                cs.curveTo(px + rad, py + k, px + k, py + rad, px, py + rad)
                cs.curveTo(px - k, py + rad, px - rad, py + k, px - rad, py)
                cs.curveTo(px - rad, py - k, px - k, py - rad, px, py - rad)
                cs.curveTo(px + k, py - rad, px + rad, py - k, px + rad, py)
                cs.closePath()
                cs.fill()
            } else {
                val first = stroke.points.first()
                cs.moveTo(
                    rect.left + first.x * rect.width,
                    rect.bottom + (1f - first.y) * rect.height
                )
                for (i in 1 until stroke.points.size) {
                    val p = stroke.points[i]
                    cs.lineTo(
                        rect.left + p.x * rect.width,
                        rect.bottom + (1f - p.y) * rect.height
                    )
                }
                cs.stroke()
            }
            cs.restoreGraphicsState()
        }

        cs.restoreGraphicsState()
    }
}
