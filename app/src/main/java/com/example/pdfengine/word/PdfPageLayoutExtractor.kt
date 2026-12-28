package com.example.pdfengine.word

import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PointF
import com.example.ocr.ConfigurableOfflineOcrEngine
import com.example.ocr.OcrConfig
import com.example.ocr.OfflineOcrEngine
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfBoxSecurityAndInspection
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.ByteArrayOutputStream
import java.util.IdentityHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Extracts positioned styled text runs, vector table/divider segments, embedded images, and
 * scanned-page OCR blocks from a single [PDPage] at a time, keeping memory strictly bounded.
 */
internal class PdfPageLayoutExtractor(
    private val doc: PDDocument,
    private val zipOut: ZipOutputStream,
    private val ocrEngine: OfflineOcrEngine
) {
    private val pdfRenderer by lazy { PDFRenderer(doc) }
    private val mediaByCosObject = IdentityHashMap<COSBase, EmbeddedMediaRef>()
    private val emittedMedia = mutableListOf<EmbeddedMediaRef>()
    private var nextImageIndex = 1
    private var nextRelIndex = 2 // rId1 reserved for styles.xml

    val mediaRelationships: List<EmbeddedMediaRef>
        get() = emittedMedia.toList()

    fun extractPage(pageIndex0: Int): PageLayoutExtraction {
        val page = doc.getPage(pageIndex0)
        val pageNumber = pageIndex0 + 1
        val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
        val displayW = geometry.displayWidth.coerceAtLeast(1f)
        val displayH = geometry.displayHeight.coerceAtLeast(1f)

        // Pass 1: Positioned styled text runs via PDFTextStripper (rotation-normalized display coords)
        val spans = collectTextSpans(pageNumber, page)

        // Pass 2: Vector lines/rects & embedded raster image placements via PDFGraphicsStreamEngine
        val graphicsCollector = PageGraphicsCollector(
            page = page,
            geometryLeft = geometry.left,
            geometryBottom = geometry.bottom,
            geometryWidth = geometry.width,
            geometryHeight = geometry.height,
            rotation = geometry.rotation,
            displayW = displayW,
            displayH = displayH,
            mediaRegistrar = ::registerEmbeddedImage
        )
        runCatching {
            graphicsCollector.processPage(page)
        }

        val extractedImages = graphicsCollector.images
        val totalNonWhitespaceChars = spans.sumOf { span -> span.text.count { !it.isWhitespace() } }
        val maxImageCoverage = extractedImages.maxOfOrNull { img ->
            (img.widthPt * img.heightPt) / (displayW * displayH).coerceAtLeast(1f)
        } ?: 0f

        val hasRasterImages = graphicsCollector.sawAnyRasterImage || extractedImages.isNotEmpty()
        val isScannedPage = totalNonWhitespaceChars < 12 && (hasRasterImages && maxImageCoverage >= 0.15f)

        var finalSpans = spans
        var ocrApplied = false
        var ocrMissingWarning: String? = null

        if (isScannedPage) {
            PdfBoxEngineRuntime.checkNotInterrupted()
            if (ocrEngine.isAvailable) {
                val ocrBitmap = renderPageForOcr(pageIndex0, displayW, displayH)
                if (ocrBitmap != null) {
                    try {
                        PdfBoxEngineRuntime.checkNotInterrupted()
                        val ocrResult = if (ocrEngine is ConfigurableOfflineOcrEngine) {
                            ocrEngine.recognizePage(
                                pageNumber = pageNumber,
                                pageBitmap = ocrBitmap,
                                pageWidthPt = displayW,
                                pageHeightPt = displayH,
                                config = OcrConfig()
                            )
                        } else {
                            ocrEngine.recognizePage(
                                pageNumber = pageNumber,
                                pageBitmap = ocrBitmap,
                                pageWidthPt = displayW,
                                pageHeightPt = displayH
                            )
                        }
                        PdfBoxEngineRuntime.checkNotInterrupted()
                        if (ocrResult.hasText) {
                            ocrApplied = true
                            val confPct = (ocrResult.averageConfidence * 100f).roundToInt().coerceIn(0, 100)
                            if (confPct < 60) {
                                ocrMissingWarning =
                                    "Page $pageNumber had low offline OCR confidence ($confPct%); review converted wording."
                            }
                            finalSpans = ocrResult.blocks.flatMap { block ->
                                block.lines.filter { it.text.isNotBlank() }.map { line ->
                                    val left = (line.bounds.left * displayW).coerceIn(0f, displayW)
                                    val right = (line.bounds.right * displayW).coerceIn(left + 1f, displayW)
                                    val top = (line.bounds.top * displayH).coerceIn(0f, displayH)
                                    val bottom = (line.bounds.bottom * displayH).coerceIn(top + 2f, displayH)
                                    val estFontSize = (line.estimatedFontSizePt ?: ((bottom - top) * 0.85f))
                                        .coerceIn(6f, 48f)
                                    ExtractedSpan(
                                        text = line.text.trim(),
                                        leftPt = left,
                                        topPt = top,
                                        rightPt = right,
                                        bottomPt = bottom,
                                        baselinePt = bottom - estFontSize * 0.18f,
                                        fontSizePt = estFontSize,
                                        fontName = "OCR",
                                        isBold = line.isBold,
                                        isItalic = false,
                                        colorRgb = 0x111111,
                                        fromOcr = true
                                    )
                                }
                            }
                        } else {
                            ocrMissingWarning = "Page $pageNumber appears scanned, but OCR detected no readable text."
                        }
                    } finally {
                        if (!ocrBitmap.isRecycled) {
                            ocrBitmap.recycle()
                        }
                    }
                }
            } else {
                ocrMissingWarning =
                    "Page $pageNumber appears scanned (image-only). Offline OCR module is not yet installed; page image preserved."
            }
        }

        // On digital text pages that also have full-page background decorative white rectangles/fills,
        // still keep embedded non-trivial images cleanly.
        return PageLayoutExtraction(
            pageNumber = pageNumber,
            displayWidthPt = displayW,
            displayHeightPt = displayH,
            spans = finalSpans,
            segments = graphicsCollector.segments,
            images = extractedImages,
            hasRasterImages = hasRasterImages,
            isScannedPage = isScannedPage,
            ocrApplied = ocrApplied,
            ocrMissingWarning = ocrMissingWarning
        )
    }

    private fun collectTextSpans(pageNumber: Int, page: PDPage): List<ExtractedSpan> {
        val collector = object : PDFTextStripper() {
            val collected = mutableListOf<ExtractedSpan>()

            init {
                startPage = pageNumber
                endPage = pageNumber
                sortByPosition = true
            }

            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                if (textPositions.isEmpty()) return
                // Split into word/style sub-runs so inline bold/italic/size transitions are preserved accurately.
                val buffer = StringBuilder()
                var curBold = false
                var curItalic = false
                var curSize = 11f
                var curColor = 0x111111
                var curFontName = ""
                var minX = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var minTop = Float.POSITIVE_INFINITY
                var maxBottom = Float.NEGATIVE_INFINITY
                var baselineSum = 0f
                var count = 0

                fun flushRun() {
                    if (buffer.isNotEmpty() && count > 0) {
                        val content = buffer.toString()
                        if (content.any { !it.isWhitespace() }) {
                            val top = if (minTop.isFinite()) minTop else 0f
                            val bottom = if (maxBottom.isFinite()) maxBottom.coerceAtLeast(top + 2f) else top + curSize
                            val left = if (minX.isFinite()) minX else 0f
                            val right = if (maxX.isFinite()) maxX.coerceAtLeast(left + 1f) else left + curSize
                            collected += ExtractedSpan(
                                text = content,
                                leftPt = left,
                                topPt = top,
                                rightPt = right,
                                bottomPt = bottom,
                                baselinePt = baselineSum / count,
                                fontSizePt = curSize,
                                fontName = curFontName,
                                isBold = curBold,
                                isItalic = curItalic,
                                colorRgb = curColor
                            )
                        }
                    }
                    buffer.setLength(0)
                    minX = Float.POSITIVE_INFINITY
                    maxX = Float.NEGATIVE_INFINITY
                    minTop = Float.POSITIVE_INFINITY
                    maxBottom = Float.NEGATIVE_INFINITY
                    baselineSum = 0f
                    count = 0
                }

                for (tp in textPositions) {
                    val ch = tp.unicode ?: continue
                    val font = tp.font
                    val fontInfo = classifyFont(font)
                    val ptSize = resolveFontSizePt(tp)
                    val tpColor = safeGraphicsColorRgb()

                    val styleChanged = count > 0 && (
                        fontInfo.isBold != curBold ||
                            fontInfo.isItalic != curItalic ||
                            abs(ptSize - curSize) > 0.6f ||
                            tpColor != curColor
                        )
                    val gap = if (count > 0) tp.xDirAdj - maxX else 0f
                    val hugeGap = count > 0 && gap > (curSize * 1.15f)
                    if (styleChanged || hugeGap) {
                        flushRun()
                    }
                    if (count == 0) {
                        curBold = fontInfo.isBold
                        curItalic = fontInfo.isItalic
                        curSize = ptSize
                        curColor = tpColor
                        curFontName = fontInfo.cleanName
                    }

                    buffer.append(ch)
                    val x0 = tp.xDirAdj
                    val x1 = x0 + tp.widthDirAdj.coerceAtLeast(0f)
                    val h = tp.heightDir.coerceAtLeast(ptSize * 0.72f)
                    val baseline = tp.yDirAdj
                    val top = baseline - h
                    minX = minOf(minX, x0)
                    maxX = maxOf(maxX, x1)
                    minTop = minOf(minTop, top)
                    maxBottom = maxOf(maxBottom, baseline + ptSize * 0.2f)
                    baselineSum += baseline
                    count++
                }
                flushRun()
            }

            private fun safeGraphicsColorRgb(): Int {
                return try {
                    graphicsState.nonStrokingColor.toRGB() and 0x00FFFFFF
                } catch (_: Exception) {
                    0x111111
                }
            }
        }
        return try {
            // Writer is intentionally discarded because writeString captures styled spans directly.
            collector.writeText(doc, java.io.StringWriter())
            collector.collected
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun renderPageForOcr(pageIndex0: Int, displayW: Float, displayH: Float): Bitmap? {
        return try {
            val longestPt = maxOf(displayW, displayH).coerceAtLeast(1f)
            val scale = (OCR_RENDER_MAX_EDGE / longestPt).coerceIn(1.0f, 2.5f)
            PdfBoxEngineRuntime.runWithJpxCodecGuard {
                pdfRenderer.renderImage(pageIndex0, scale)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun registerEmbeddedImage(pdImage: PDImage): EmbeddedMediaRef? {
        val cosBase = pdImage.cosObject
        mediaByCosObject[cosBase]?.let { return it }

        return try {
            val imgW = pdImage.width
            val imgH = pdImage.height
            if (imgW < 8 || imgH < 8) return null

            val isPureJpeg = pdImage is PDImageXObject &&
                "jpg".equals(pdImage.suffix, ignoreCase = true) &&
                pdImage.cosObject.getItem(COSName.SMASK) == null &&
                pdImage.cosObject.getItem(COSName.MASK) == null

            val mediaBytes: ByteArray
            val ext: String
            val contentType: String

            if (isPureJpeg) {
                val jpegBytes = ByteArrayOutputStream().use { baos ->
                    pdImage.createInputStream(
                        listOf(COSName.DCT_DECODE.name, COSName.DCT_DECODE_ABBREVIATION.name)
                    ).use { input ->
                        PdfBoxEngineRuntime.copyStreamInterruptibly(input, baos)
                    }
                    baos.toByteArray()
                }
                if (jpegBytes.isEmpty()) return null
                mediaBytes = jpegBytes
                ext = "jpg"
                contentType = "image/jpeg"
            } else {
                val rawBmp = PdfBoxEngineRuntime.runWithJpxCodecGuard { pdImage.image } ?: return null
                var scaledBmp: Bitmap? = null
                try {
                    val maxDim = maxOf(rawBmp.width, rawBmp.height)
                    val targetBmp = if (maxDim > WORD_EMBED_MAX_IMAGE_EDGE) {
                        val ratio = WORD_EMBED_MAX_IMAGE_EDGE.toFloat() / maxDim.toFloat()
                        val w = (rawBmp.width * ratio).roundToInt().coerceAtLeast(1)
                        val h = (rawBmp.height * ratio).roundToInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(rawBmp, w, h, true).also { scaledBmp = it }
                    } else {
                        rawBmp
                    }
                    val baos = ByteArrayOutputStream()
                    val format = if (targetBmp.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    val quality = if (format == Bitmap.CompressFormat.JPEG) 86 else 100
                    targetBmp.compress(format, quality, baos)
                    mediaBytes = baos.toByteArray()
                    ext = if (format == Bitmap.CompressFormat.PNG) "png" else "jpg"
                    contentType = if (format == Bitmap.CompressFormat.PNG) "image/png" else "image/jpeg"
                } finally {
                    val toRecycle = scaledBmp
                    if (toRecycle != null && toRecycle !== rawBmp && !toRecycle.isRecycled) {
                        toRecycle.recycle()
                    }
                }
            }

            if (mediaBytes.size > MAX_SINGLE_EMBEDDED_IMAGE_BYTES) return null

            val fileName = "image_${nextImageIndex++}.$ext"
            val targetPath = "word/media/$fileName"
            val rId = "rId${nextRelIndex++}"
            val ref = EmbeddedMediaRef(
                relationshipId = rId,
                targetPath = targetPath,
                contentType = contentType,
                extension = ext,
                pixelWidth = imgW,
                pixelHeight = imgH
            )
            zipOut.putNextEntry(ZipEntry(targetPath))
            zipOut.write(mediaBytes)
            zipOut.closeEntry()

            mediaByCosObject[cosBase] = ref
            emittedMedia += ref
            ref
        } catch (_: Throwable) {
            null
        }
    }

    private data class FontClassification(
        val cleanName: String,
        val isBold: Boolean,
        val isItalic: Boolean
    )

    private fun classifyFont(font: PDFont?): FontClassification {
        val rawName = font?.name.orEmpty()
        val afterPlus = rawName.substringAfter('+', rawName)
        val descriptor = runCatching { font?.fontDescriptor }.getOrNull()
        val isBold = descriptor?.isForceBold == true ||
            (descriptor?.fontWeight ?: 0f) >= 600f ||
            BOLD_REGEX.containsMatchIn(afterPlus)
        val isItalic = descriptor?.isItalic == true ||
            abs(descriptor?.italicAngle ?: 0f) > 1f ||
            ITALIC_REGEX.containsMatchIn(afterPlus)
        return FontClassification(afterPlus, isBold, isItalic)
    }

    private fun resolveFontSizePt(tp: TextPosition): Float {
        val reported = tp.fontSizeInPt
        if (reported.isFinite() && reported in 4f..144f) return reported
        val dir = tp.heightDir * 1.25f
        return if (dir.isFinite() && dir in 4f..144f) dir else 11f
    }

    private class PageGraphicsCollector(
        page: PDPage,
        private val geometryLeft: Float,
        private val geometryBottom: Float,
        private val geometryWidth: Float,
        private val geometryHeight: Float,
        private val rotation: Int,
        private val displayW: Float,
        private val displayH: Float,
        private val mediaRegistrar: (PDImage) -> EmbeddedMediaRef?
    ) : PDFGraphicsStreamEngine(page) {

        val segments = mutableListOf<ExtractedSegment>()
        val images = mutableListOf<ExtractedImagePlacement>()
        var sawAnyRasterImage: Boolean = false

        private val pendingSubpathSegments = mutableListOf<ExtractedSegment>()
        private var currentX = 0f
        private var currentY = 0f
        private var startX = 0f
        private var startY = 0f

        private fun mapPdfPointToDisplay(pdfX: Float, pdfY: Float): Pair<Float, Float> {
            val safeW = geometryWidth.coerceAtLeast(1f)
            val safeH = geometryHeight.coerceAtLeast(1f)
            val rot = ((rotation % 360) + 360) % 360
            val u: Float
            val v: Float
            when (rot) {
                90 -> {
                    u = (pdfY - geometryBottom) / safeH
                    v = (pdfX - geometryLeft) / safeW
                }
                180 -> {
                    u = 1f - (pdfX - geometryLeft) / safeW
                    v = (pdfY - geometryBottom) / safeH
                }
                270 -> {
                    u = 1f - (pdfY - geometryBottom) / safeH
                    v = 1f - (pdfX - geometryLeft) / safeW
                }
                else -> {
                    u = (pdfX - geometryLeft) / safeW
                    v = 1f - (pdfY - geometryBottom) / safeH
                }
            }
            return (u * displayW) to (v * displayH)
        }

        override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {
            val d0 = mapPdfPointToDisplay(p0.x, p0.y)
            val d1 = mapPdfPointToDisplay(p1.x, p1.y)
            val d2 = mapPdfPointToDisplay(p2.x, p2.y)
            val d3 = mapPdfPointToDisplay(p3.x, p3.y)
            pendingSubpathSegments += ExtractedSegment(d0.first, d0.second, d1.first, d1.second)
            pendingSubpathSegments += ExtractedSegment(d1.first, d1.second, d2.first, d2.second)
            pendingSubpathSegments += ExtractedSegment(d2.first, d2.second, d3.first, d3.second)
            pendingSubpathSegments += ExtractedSegment(d3.first, d3.second, d0.first, d0.second)
        }

        override fun drawImage(pdImage: PDImage) {
            sawAnyRasterImage = true
            val ctm = graphicsState.currentTransformationMatrix
            // Unit image square [0,0]..[1,1] transformed via CTM
            val p00 = ctm.transformPoint(0f, 0f)
            val p10 = ctm.transformPoint(1f, 0f)
            val p11 = ctm.transformPoint(1f, 1f)
            val p01 = ctm.transformPoint(0f, 1f)

            val d00 = mapPdfPointToDisplay(p00.x, p00.y)
            val d10 = mapPdfPointToDisplay(p10.x, p10.y)
            val d11 = mapPdfPointToDisplay(p11.x, p11.y)
            val d01 = mapPdfPointToDisplay(p01.x, p01.y)

            val left = minOf(d00.first, d10.first, d11.first, d01.first).coerceIn(0f, displayW)
            val right = maxOf(d00.first, d10.first, d11.first, d01.first).coerceIn(0f, displayW)
            val top = minOf(d00.second, d10.second, d11.second, d01.second).coerceIn(0f, displayH)
            val bottom = maxOf(d00.second, d10.second, d11.second, d01.second).coerceIn(0f, displayH)

            if (right - left < 12f || bottom - top < 12f) return
            val ref = mediaRegistrar(pdImage) ?: return
            images += ExtractedImagePlacement(
                mediaRef = ref,
                leftPt = left,
                topPt = top,
                rightPt = right,
                bottomPt = bottom
            )
        }

        override fun clip(windingRule: Path.FillType) {}

        override fun moveTo(x: Float, y: Float) {
            val (dx, dy) = mapPdfPointToDisplay(x, y)
            currentX = dx
            currentY = dy
            startX = dx
            startY = dy
        }

        override fun lineTo(x: Float, y: Float) {
            val (dx, dy) = mapPdfPointToDisplay(x, y)
            pendingSubpathSegments += ExtractedSegment(currentX, currentY, dx, dy)
            currentX = dx
            currentY = dy
        }

        override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {
            val (dx, dy) = mapPdfPointToDisplay(x3, y3)
            currentX = dx
            currentY = dy
        }

        override fun getCurrentPoint(): PointF = PointF(currentX, currentY)

        override fun closePath() {
            if (abs(currentX - startX) > 0.5f || abs(currentY - startY) > 0.5f) {
                pendingSubpathSegments += ExtractedSegment(currentX, currentY, startX, startY)
            }
            currentX = startX
            currentY = startY
        }

        override fun endPath() {
            pendingSubpathSegments.clear()
        }

        override fun strokePath() {
            commitSubpaths()
        }

        override fun fillPath(windingRule: Path.FillType) {
            // Thin filled rectangles (height <= 3pt or width <= 3pt) act as grid rules in PDFs!
            if (pendingSubpathSegments.size == 4) {
                val minX = pendingSubpathSegments.minOf { it.minX }
                val maxX = pendingSubpathSegments.maxOf { it.maxX }
                val minY = pendingSubpathSegments.minOf { it.minY }
                val maxY = pendingSubpathSegments.maxOf { it.maxY }
                if (maxY - minY <= 3.5f && maxX - minX >= 10f) {
                    val midY = (minY + maxY) * 0.5f
                    segments += ExtractedSegment(minX, midY, maxX, midY)
                } else if (maxX - minX <= 3.5f && maxY - minY >= 10f) {
                    val midX = (minX + maxX) * 0.5f
                    segments += ExtractedSegment(midX, minY, midX, maxY)
                }
            }
            pendingSubpathSegments.clear()
        }

        override fun fillAndStrokePath(windingRule: Path.FillType) {
            commitSubpaths()
        }

        override fun shadingFill(shadingName: COSName) {}

        private fun commitSubpaths() {
            for (seg in pendingSubpathSegments) {
                if (seg.isHorizontal || seg.isVertical) {
                    segments += seg
                }
            }
            pendingSubpathSegments.clear()
        }
    }

    private companion object {
        const val WORD_EMBED_MAX_IMAGE_EDGE = 1280
        const val OCR_RENDER_MAX_EDGE = 1500f
        const val MAX_SINGLE_EMBEDDED_IMAGE_BYTES = 4 * 1024 * 1024
        val BOLD_REGEX = Regex("(?i)(bold|black|heavy|semibold|demi)")
        val ITALIC_REGEX = Regex("(?i)(italic|oblique)")
    }
}
