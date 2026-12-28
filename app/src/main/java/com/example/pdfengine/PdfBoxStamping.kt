package com.example.pdfengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import com.example.PageAnnotationSet
import com.example.PagePoint
import com.example.PdfPageGeometry
import com.example.PdfShapeAnnotation
import com.example.PdfShapeKind
import com.example.PdfStroke
import com.example.PdfTextAnnotation
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.OutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * PdfBox-Android stamping operations: page numbering, single/tiled watermarks,
 * signatures, overlay bitmaps, and geometry-aware vector annotations.
 */
internal object PdfBoxStamping {

    fun addPageNumbers(
        context: Context,
        pdfUri: Uri,
        position: String,
        startNumber: Int,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        onProgress(0.08f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            val totalPages = doc.numberOfPages
            val safeTotal = totalPages.coerceAtLeast(1)
            val font = PdfBoxEngineRuntime.resolvePdfFont(context, doc, startNumber.toString(), bold = true)
            val fontSize = 11f
            val margin = 36f

            val isLeft = position.contains("left")
            val isCenter = position.contains("center")
            val isTop = position.contains("top")

            for (i in 1..totalPages) {
                PdfBoxEngineRuntime.checkNotInterrupted()
                val page = doc.getPage(i - 1)
                val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
                val displayW = geometry.displayWidth.coerceAtLeast(1f)
                val displayH = geometry.displayHeight.coerceAtLeast(1f)

                val labelText = (startNumber + (i - 1)).toString()
                val textWidth = PdfBoxEngineRuntime.safeStringWidth(font, labelText, fontSize)

                val visualLeftX = when {
                    isLeft -> margin
                    isCenter -> (displayW - textWidth) / 2f
                    else -> (displayW - margin - textWidth).coerceAtLeast(0f)
                }
                val visualBaselineFromTop = if (isTop) {
                    margin + fontSize * 0.85f
                } else {
                    (displayH - margin).coerceAtLeast(fontSize)
                }

                val baselineNorm = PagePoint(
                    x = (visualLeftX / displayW).coerceIn(0f, 1f),
                    y = (visualBaselineFromTop / displayH).coerceIn(0f, 1f)
                )
                val matrix = geometry.textMatrixFor(baselineNorm)

                PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
                    cs.saveGraphicsState()
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.setTextMatrix(Matrix(matrix.a, matrix.b, matrix.c, matrix.d, matrix.x, matrix.y))
                    cs.showText(labelText)
                    cs.endText()
                    cs.restoreGraphicsState()
                }

                val frac = 0.14f + 0.74f * (i.toFloat() / safeTotal.toFloat())
                onProgress(frac, "Numbering page $i of $totalPages...")
            }

            onProgress(0.92f, "Finalizing numbered PDF...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "numbered_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
            onProgress(0.96f, "Numbering complete")
        }
    }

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
        onProgress(0.10f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            val totalPages = doc.numberOfPages
            val safeTotal = totalPages.coerceAtLeast(1)
            val font = PdfBoxEngineRuntime.resolvePdfFont(context, doc, watermarkText, bold = true)
            val safeText = PdfBoxEngineRuntime.filterEncodableText(font, watermarkText)
            val alpha = opacity.coerceIn(0.05f, 1f)
            val extGState = PDExtendedGraphicsState().apply {
                nonStrokingAlphaConstant = alpha
            }

            for (i in 1..totalPages) {
                PdfBoxEngineRuntime.checkNotInterrupted()
                val page = doc.getPage(i - 1)
                val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
                val displayW = geometry.displayWidth.coerceAtLeast(1f)
                val displayH = geometry.displayHeight.coerceAtLeast(1f)

                PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
                    cs.saveGraphicsState()
                    cs.setGraphicsStateParameters(extGState)

                    val effectiveFontSize = if (tiled) {
                        (fontSize * 0.65f).coerceIn(14f, 44f)
                    } else {
                        fontSize
                    }
                    val textWidth = PdfBoxEngineRuntime.safeStringWidth(font, safeText, effectiveFontSize)
                    val totalAngleRad = Math.toRadians((rotation + geometry.rotation).toDouble())

                    if (tiled) {
                        val cols = 3
                        val rows = 4
                        val stepX = displayW / cols
                        val stepY = displayH / rows
                        for (row in 0 until rows) {
                            for (col in 0 until cols) {
                                val normX = ((col + 0.5f) * stepX) / displayW
                                val normY = ((row + 0.5f) * stepY) / displayH
                                drawCenteredRotatedText(
                                    cs = cs,
                                    font = font,
                                    fontSize = effectiveFontSize,
                                    text = safeText,
                                    textWidth = textWidth,
                                    centerPdf = geometry.toPdfPoint(PagePoint(normX, normY)),
                                    angleRad = totalAngleRad
                                )
                            }
                        }
                    } else {
                        drawCenteredRotatedText(
                            cs = cs,
                            font = font,
                            fontSize = effectiveFontSize,
                            text = safeText,
                            textWidth = textWidth,
                            centerPdf = geometry.toPdfPoint(PagePoint(0.5f, 0.5f)),
                            angleRad = totalAngleRad
                        )
                    }
                    cs.restoreGraphicsState()
                }

                val frac = 0.14f + 0.74f * (i.toFloat() / safeTotal.toFloat())
                onProgress(frac, "Watermarking page $i of $totalPages...")
            }

            onProgress(0.94f, "Finalizing watermarked PDF...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "watermarked_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
        }
    }

    private fun drawCenteredRotatedText(
        cs: PDPageContentStream,
        font: com.tom_roush.pdfbox.pdmodel.font.PDFont,
        fontSize: Float,
        text: String,
        textWidth: Float,
        centerPdf: com.example.PdfPoint,
        angleRad: Double
    ) {
        if (text.isEmpty()) return
        val cosA = cos(angleRad).toFloat()
        val sinA = sin(angleRad).toFloat()
        val dx = -textWidth / 2f
        val dy = -fontSize * 0.35f
        val tx = centerPdf.x + (dx * cosA - dy * sinA)
        val ty = centerPdf.y + (dx * sinA + dy * cosA)

        cs.beginText()
        cs.setFont(font, fontSize)
        cs.setTextMatrix(Matrix(cosA, sinA, -sinA, cosA, tx, ty))
        cs.showText(text)
        cs.endText()
    }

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
        require(!signatureBitmap.isRecycled && signatureBitmap.width > 0 && signatureBitmap.height > 0) {
            "Signature image is missing or invalid"
        }
        onProgress(0.12f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            val targetPageNum = if (pageIndex in 1..doc.numberOfPages) pageIndex else 1
            val page = doc.getPage(targetPageNum - 1)
            val pageBox = page.cropBox ?: page.mediaBox
            val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)

            onProgress(0.38f, "Encoding signature...")
            val pdSignature = LosslessFactory.createFromImage(doc, signatureBitmap)

            val targetWidth = geometry.displayWidth * widthRatio.coerceIn(0.1f, 0.9f)
            val targetHeight = (targetWidth / signatureBitmap.width) * signatureBitmap.height

            val clampedLeft = (geometry.displayWidth * xRatio.coerceIn(0f, 1f))
                .coerceIn(0f, (geometry.displayWidth - targetWidth).coerceAtLeast(0f))
            val clampedTop = (geometry.displayHeight * yRatio.coerceIn(0f, 1f))
                .coerceIn(0f, (geometry.displayHeight - targetHeight).coerceAtLeast(0f))

            val u0 = (clampedLeft / geometry.displayWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val u1 = ((clampedLeft + targetWidth) / geometry.displayWidth.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val vTop = (clampedTop / geometry.displayHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)
            val vBottom = ((clampedTop + targetHeight) / geometry.displayHeight.coerceAtLeast(1f)).coerceIn(0f, 1f)

            val pOrigin = geometry.toPdfPoint(PagePoint(u0, vBottom))
            val pRight = geometry.toPdfPoint(PagePoint(u1, vBottom))
            val pTop = geometry.toPdfPoint(PagePoint(u0, vTop))

            onProgress(0.68f, "Applying signature to page $targetPageNum...")
            PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                cs.addRect(pageBox.lowerLeftX, pageBox.lowerLeftY, pageBox.width, pageBox.height)
                cs.clip()
                val matrix = Matrix(
                    pRight.x - pOrigin.x,
                    pRight.y - pOrigin.y,
                    pTop.x - pOrigin.x,
                    pTop.y - pOrigin.y,
                    pOrigin.x,
                    pOrigin.y
                )
                cs.drawImage(pdSignature, matrix)
                cs.restoreGraphicsState()
            }

            onProgress(0.94f, "Finalizing signed PDF...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "signed_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
        }
    }

    fun stampOverlayOnPdfPage(
        context: Context,
        pdfUri: Uri,
        overlayBitmap: Bitmap,
        pageIndex: Int,
        outputStream: OutputStream
    ) {
        require(!overlayBitmap.isRecycled && overlayBitmap.width > 0 && overlayBitmap.height > 0) {
            "Overlay bitmap is invalid"
        }
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            val targetPageNum = if (pageIndex in 1..doc.numberOfPages) pageIndex else 1
            val page = doc.getPage(targetPageNum - 1)
            val pageSize = page.cropBox ?: page.mediaBox
            val pdOverlay = LosslessFactory.createFromImage(doc, overlayBitmap)

            val imgW = overlayBitmap.width.toFloat().coerceAtLeast(1f)
            val imgH = overlayBitmap.height.toFloat().coerceAtLeast(1f)
            val scale = minOf(pageSize.width / imgW, pageSize.height / imgH)
            val drawW = imgW * scale
            val drawH = imgH * scale

            PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(pdOverlay, pageSize.lowerLeftX, pageSize.lowerLeftY, drawW, drawH)
            }

            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "overlay_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
        }
    }

    fun stampAnnotationsOnPdfPages(
        context: Context,
        pdfUri: Uri,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ) {
        val nonEmptyPages = annotationsByPage.filterValues { !it.isEmpty }
        if (nonEmptyPages.isEmpty()) {
            onProgress(0.45f, "Copying PDF...")
            val input = context.contentResolver.openInputStream(pdfUri)
                ?: throw java.io.FileNotFoundException("Failed to open input stream")
            input.use { PdfBoxEngineRuntime.copyStreamInterruptibly(it, outputStream) }
            onProgress(0.95f, "Finalizing PDF...")
            return
        }

        onProgress(0.12f, "Opening PDF...")
        PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            require(nonEmptyPages.keys.all { it in 1..doc.numberOfPages }) {
                "Annotation page is out of range"
            }

            val totalAnnotated = nonEmptyPages.size.coerceAtLeast(1)
            var processed = 0
            for ((pageNumber, annotations) in nonEmptyPages) {
                PdfBoxEngineRuntime.checkNotInterrupted()
                val page = doc.getPage(pageNumber - 1)
                val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
                stampSinglePageAnnotations(context, doc, page, geometry, annotations)
                processed++
                val frac = 0.16f + 0.74f * (processed.toFloat() / totalAnnotated.toFloat())
                onProgress(frac, "Applying annotations ($processed/$totalAnnotated)...")
            }

            onProgress(0.95f, "Finalizing annotated PDF...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "annotated_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
        }
    }

    internal fun stampSinglePageAnnotations(
        context: Context,
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        annotations: PageAnnotationSet
    ) {
        if (annotations.isEmpty) return
        val pageBox = page.cropBox ?: page.mediaBox
        PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
            cs.saveGraphicsState()
            cs.addRect(pageBox.lowerLeftX, pageBox.lowerLeftY, pageBox.width, pageBox.height)
            cs.clip()

            annotations.strokes.forEach { stroke ->
                drawPdfStroke(cs, geometry, stroke)
            }
            annotations.shapes.forEach { shape ->
                drawPdfShape(cs, geometry, shape)
            }
            annotations.text?.takeIf { it.text.isNotBlank() }?.let { text ->
                val textFont = PdfBoxEngineRuntime.resolvePdfFont(context, doc, text.text, bold = true)
                drawPdfText(cs, geometry, textFont, text)
            }

            cs.restoreGraphicsState()
        }
    }

    private fun drawPdfStroke(
        cs: PDPageContentStream,
        geometry: PdfPageGeometry,
        stroke: PdfStroke
    ) {
        if (stroke.points.isEmpty()) return
        val color = stroke.colorArgb
        val width = (stroke.width * geometry.displayWidth).coerceAtLeast(0.1f)
        val opacity = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
        val gState = PDExtendedGraphicsState().apply {
            strokingAlphaConstant = opacity
            nonStrokingAlphaConstant = opacity
        }

        cs.saveGraphicsState()
        cs.setGraphicsStateParameters(gState)
        val r = Color.red(color) / 255f
        val g = Color.green(color) / 255f
        val b = Color.blue(color) / 255f
        cs.setStrokingColor(r, g, b)
        cs.setNonStrokingColor(r, g, b)
        cs.setLineWidth(width)
        cs.setLineCapStyle(1) // Round cap
        cs.setLineJoinStyle(1) // Round join

        if (stroke.points.size == 1) {
            val point = geometry.toPdfPoint(stroke.points.first())
            fillCircle(cs, point.x, point.y, width / 2f)
        } else {
            val firstPoint = geometry.toPdfPoint(stroke.points.first())
            cs.moveTo(firstPoint.x, firstPoint.y)
            stroke.points.drop(1).forEach { pagePoint ->
                val point = geometry.toPdfPoint(pagePoint)
                cs.lineTo(point.x, point.y)
            }
            cs.stroke()
        }
        cs.restoreGraphicsState()
    }

    private fun fillCircle(cs: PDPageContentStream, cx: Float, cy: Float, r: Float) {
        val k = 0.55228475f * r
        cs.moveTo(cx + r, cy)
        cs.curveTo(cx + r, cy + k, cx + k, cy + r, cx, cy + r)
        cs.curveTo(cx - k, cy + r, cx - r, cy + k, cx - r, cy)
        cs.curveTo(cx - r, cy - k, cx - k, cy - r, cx, cy - r)
        cs.curveTo(cx + k, cy - r, cx + r, cy - k, cx + r, cy)
        cs.closePath()
        cs.fill()
    }

    private fun drawPdfShape(
        cs: PDPageContentStream,
        geometry: PdfPageGeometry,
        shape: PdfShapeAnnotation
    ) {
        val color = shape.colorArgb
        val width = (shape.strokeWidth * geometry.displayWidth).coerceAtLeast(0.5f)
        val opacity = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
        val gState = PDExtendedGraphicsState().apply {
            strokingAlphaConstant = opacity
        }

        cs.saveGraphicsState()
        cs.setGraphicsStateParameters(gState)
        cs.setStrokingColor(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        cs.setLineWidth(width)
        cs.setLineCapStyle(1)
        cs.setLineJoinStyle(1)

        when (shape.kind) {
            PdfShapeKind.LINE -> {
                val p1 = geometry.toPdfPoint(shape.start)
                val p2 = geometry.toPdfPoint(shape.end)
                cs.moveTo(p1.x, p1.y)
                cs.lineTo(p2.x, p2.y)
                cs.stroke()
            }
            PdfShapeKind.RECTANGLE -> {
                val minX = minOf(shape.start.x, shape.end.x)
                val maxX = maxOf(shape.start.x, shape.end.x)
                val minY = minOf(shape.start.y, shape.end.y)
                val maxY = maxOf(shape.start.y, shape.end.y)
                val c1 = geometry.toPdfPoint(PagePoint(minX, minY))
                val c2 = geometry.toPdfPoint(PagePoint(maxX, minY))
                val c3 = geometry.toPdfPoint(PagePoint(maxX, maxY))
                val c4 = geometry.toPdfPoint(PagePoint(minX, maxY))
                cs.moveTo(c1.x, c1.y)
                cs.lineTo(c2.x, c2.y)
                cs.lineTo(c3.x, c3.y)
                cs.lineTo(c4.x, c4.y)
                cs.closeAndStroke()
            }
            PdfShapeKind.OVAL -> {
                val cx = (shape.start.x + shape.end.x) / 2f
                val cy = (shape.start.y + shape.end.y) / 2f
                val rx = abs(shape.end.x - shape.start.x) / 2f
                val ry = abs(shape.end.y - shape.start.y) / 2f
                if (rx > 0.001f && ry > 0.001f) {
                    val segments = 36
                    for (i in 0..segments) {
                        val theta = (2.0 * Math.PI * i / segments)
                        val pt = geometry.toPdfPoint(
                            PagePoint(
                                x = (cx + rx * cos(theta).toFloat()).coerceIn(0f, 1f),
                                y = (cy + ry * sin(theta).toFloat()).coerceIn(0f, 1f)
                            )
                        )
                        if (i == 0) cs.moveTo(pt.x, pt.y) else cs.lineTo(pt.x, pt.y)
                    }
                    cs.closeAndStroke()
                }
            }
        }
        cs.restoreGraphicsState()
    }

    private fun drawPdfText(
        cs: PDPageContentStream,
        geometry: PdfPageGeometry,
        font: com.tom_roush.pdfbox.pdmodel.font.PDFont,
        annotation: PdfTextAnnotation
    ) {
        val fontSize = (annotation.fontSize * geometry.displayWidth).coerceAtLeast(0.1f)
        val safeDisplayHeight = geometry.displayHeight.coerceAtLeast(1f)
        val lineStepNorm = (fontSize * 1.25f) / safeDisplayHeight
        val lines = annotation.text.split(Regex("\\r\\n|\\n|\\r"))
        val color = annotation.colorArgb
        val opacity = (Color.alpha(color) / 255f).coerceIn(0f, 1f)
        val gState = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = opacity
        }

        cs.saveGraphicsState()
        cs.setGraphicsStateParameters(gState)
        cs.beginText()
        cs.setFont(font, fontSize)
        cs.setNonStrokingColor(Color.red(color) / 255f, Color.green(color) / 255f, Color.blue(color) / 255f)
        lines.forEachIndexed { lineIndex, rawLine ->
            val line = PdfBoxEngineRuntime.filterEncodableText(font, rawLine)
            val baseline = PagePoint(
                x = annotation.position.x,
                y = (annotation.position.y + fontSize / safeDisplayHeight + lineIndex * lineStepNorm).coerceIn(0f, 1f)
            )
            val matrix = geometry.textMatrixFor(baseline)
            cs.setTextMatrix(Matrix(matrix.a, matrix.b, matrix.c, matrix.d, matrix.x, matrix.y))
            if (line.isNotEmpty()) {
                cs.showText(line)
            }
        }
        cs.endText()
        cs.restoreGraphicsState()
    }
}
