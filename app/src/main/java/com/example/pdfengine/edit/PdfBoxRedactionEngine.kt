package com.example.pdfengine.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.example.PagePoint
import com.example.PdfNormalizedRect
import com.example.PdfPageGeometry
import com.example.PdfRedactionRegion
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.toPdfRect
import com.tom_roush.pdfbox.contentstream.PDFGraphicsStreamEngine
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImage
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.rendering.ImageType
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.tom_roush.pdfbox.util.Matrix
import java.util.IdentityHashMap
import kotlin.math.abs

/**
 * Performs genuine permanent PDF redaction on a single [PDPage] at a time:
 * 1. Strips intersecting text operators (`Tj`/`TJ`/`'`/`"`) and interior vector paths from page
 *    and nested Form XObject content streams (with cycle-guarded deep traversal).
 * 2. Permanently zeros/overwrites intersecting pixels inside embedded raster image XObjects at
 *    the pixel level, deterministically recycling decoded source bitmaps.
 * 3. Detects overlapping inline images (`BI..ID..EI`), unreadable raster XObjects, unparseable
 *    fonts, or cyclic/excessively deep Form XObjects and executes a fail-closed page raster
 *    flatten fallback rather than painting black bars over surviving content.
 * 4. Removes overlapping PDF annotations (`/Annots`) and cached page thumbnails (`/Thumb`).
 * 5. Sanitizes catalog and page Info/XMP/Outline/StructTree/AcroForm/Names metadata.
 */
internal object PdfBoxRedactionEngine {

    data class PageRedactionStats(
        val textOperatorsRemoved: Int = 0,
        val imageRegionsZeroed: Int = 0,
        val annotationsRemoved: Int = 0
    )

    private data class ImageInvocation(
        val resourceName: COSName,
        val ownerResources: PDResources,
        val pdImage: PDImageXObject,
        val ctm: Matrix,
        val pdfBounds: com.example.PdfRectBounds
    )

    private data class ImageCollectionResult(
        val invocations: List<ImageInvocation>,
        val overlappingInlineImage: Boolean,
        val collectionFailed: Boolean
    )

    private data class RasterRedactionResult(
        val zeroedCount: Int,
        val overlappingInlineImage: Boolean,
        val decodeFailed: Boolean
    )

    fun applyPermanentRedactionsToPage(
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        regions: List<PdfRedactionRegion>
    ): PageRedactionStats {
        if (regions.isEmpty()) return PageRedactionStats()
        val normRegions = regions.map { it.bounds.normalized() }
        val pdfRedactionRects = normRegions.map { geometry.toPdfRect(it) }

        // Step 1: Physically zero overlapping pixels inside embedded raster image XObjects
        val rasterResult = redactOverlappingRasterImages(
            doc = doc,
            page = page,
            pdfRedactionRects = pdfRedactionRects
        )

        // Step 2: Strip overlapping text glyphs & interior vector paths from page & Form XObject streams
        val streamStats = PdfBoxContentStreamRewriter.rewritePageAndForms(
            doc = doc,
            page = page,
            geometry = geometry,
            removalRects = normRegions,
            stripInteriorPathsRects = normRegions
        )

        // Step 3: Remove overlapping /Annots (links, notes, popups, widgets, highlight comments)
        val annotationsRemoved = removeOverlappingAnnotations(page, pdfRedactionRects)

        // Step 4: Drop cached page thumbnail, PieceInfo & page-level XMP metadata
        page.cosObject.removeItem(COSName.THUMB)
        page.cosObject.removeItem(COSName.PIECE_INFO)
        page.cosObject.removeItem(COSName.METADATA)

        // Step 5: Fail-closed verification — if inline images, unreadable XObjects, unparseable
        // fonts, or incomplete form traversal overlapped this page, flatten the page rasterized
        // with black redaction bars burned permanently into pixels so zero unredacted bytes survive.
        val requiresFailClosedFlatten = rasterResult.overlappingInlineImage ||
            rasterResult.decodeFailed ||
            streamStats.unparseableFontEncountered ||
            streamStats.incompleteFormTraversal

        if (requiresFailClosedFlatten) {
            flattenPageFailClosed(doc, page, geometry, normRegions)
            return PageRedactionStats(
                textOperatorsRemoved = streamStats.textOperatorsAffected.coerceAtLeast(1),
                imageRegionsZeroed = (rasterResult.zeroedCount + if (rasterResult.overlappingInlineImage) 1 else 0)
                    .coerceAtLeast(1),
                annotationsRemoved = annotationsRemoved
            )
        }

        // Step 6: Paint opaque solid black redaction indicator bars AFTER underlying content is gone
        paintPermanentRedactionBars(doc, page, geometry, normRegions)

        return PageRedactionStats(
            textOperatorsRemoved = streamStats.textOperatorsAffected,
            imageRegionsZeroed = rasterResult.zeroedCount,
            annotationsRemoved = annotationsRemoved
        )
    }

    fun sanitizeDocumentMetadata(doc: PDDocument) {
        val cleanInfo = PDDocumentInformation()
        cleanInfo.producer = "Flipp Offline PDF"
        cleanInfo.creator = "Flipp"
        doc.documentInformation = cleanInfo
        doc.documentCatalog.metadata = null
        val catalogDict = doc.documentCatalog.cosObject
        catalogDict.removeItem(COSName.METADATA)
        catalogDict.removeItem(COSName.PIECE_INFO)
        catalogDict.removeItem(COSName.OUTLINES)
        catalogDict.removeItem(COSName.STRUCT_TREE_ROOT)
        catalogDict.removeItem(COSName.ACRO_FORM)
        catalogDict.removeItem(COSName.NAMES)
        catalogDict.removeItem(COSName.OPEN_ACTION)
        catalogDict.removeItem(COSName.AA)
        catalogDict.removeItem(COSName.getPDFName("OCProperties"))
        for (page in doc.pages) {
            page.cosObject.removeItem(COSName.METADATA)
            page.cosObject.removeItem(COSName.PIECE_INFO)
            page.cosObject.removeItem(COSName.THUMB)
        }
    }

    private fun flattenPageFailClosed(
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        normRegions: List<PdfNormalizedRect>
    ) {
        val pageIndex = doc.pages.indexOf(page)
        if (pageIndex < 0) {
            throw IllegalStateException("Redacted page not found in document")
        }
        val rendered = PdfBoxEngineRuntime.runWithJpxCodecGuard {
            try {
                PDFRenderer(doc).renderImageWithDPI(pageIndex, 150f, ImageType.RGB)
            } catch (t: Throwable) {
                throw IllegalStateException(
                    "Permanent redaction failed closed on page ${pageIndex + 1}: unable to rasterize unparseable content.",
                    t
                )
            }
        }
        var mutableBmp: Bitmap? = null
        try {
            mutableBmp = if (rendered.isMutable) rendered else rendered.copy(Bitmap.Config.ARGB_8888, true)
            val canvas = Canvas(mutableBmp)
            val wipePaint = Paint().apply {
                color = Color.BLACK
                style = Paint.Style.FILL
                isAntiAlias = false
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
            }
            for (r in normRegions) {
                val left = (r.left * mutableBmp.width).coerceIn(0f, mutableBmp.width.toFloat())
                val top = (r.top * mutableBmp.height).coerceIn(0f, mutableBmp.height.toFloat())
                val right = (r.right * mutableBmp.width).coerceIn(0f, mutableBmp.width.toFloat())
                val bottom = (r.bottom * mutableBmp.height).coerceIn(0f, mutableBmp.height.toFloat())
                if (right > left && bottom > top) {
                    canvas.drawRect(left, top, right, bottom, wipePaint)
                }
            }

            // Replace all existing streams & resources on this page with the scrubbed raster snapshot
            page.cosObject.removeItem(COSName.CONTENTS)
            page.resources = PDResources()
            val flattenedImg = JPEGFactory.createFromImage(doc, mutableBmp, 0.92f)
            val box = page.cropBox ?: page.mediaBox
            PDPageContentStream(doc, page, AppendMode.OVERWRITE, true, false).use { cs ->
                val rot = ((geometry.rotation % 360) + 360) % 360
                if (rot == 0) {
                    cs.drawImage(flattenedImg, box.lowerLeftX, box.lowerLeftY, box.width, box.height)
                } else {
                    // Preserve geometry mapping for rotated pages
                    val m = Matrix()
                    when (rot) {
                        90 -> {
                            m.translate(box.lowerLeftX + box.width, box.lowerLeftY)
                            m.rotate(Math.toRadians(90.0))
                            m.scale(box.height, box.width)
                        }
                        180 -> {
                            m.translate(box.lowerLeftX + box.width, box.lowerLeftY + box.height)
                            m.rotate(Math.toRadians(180.0))
                            m.scale(box.width, box.height)
                        }
                        270 -> {
                            m.translate(box.lowerLeftX, box.lowerLeftY + box.height)
                            m.rotate(Math.toRadians(270.0))
                            m.scale(box.height, box.width)
                        }
                        else -> {
                            m.translate(box.lowerLeftX, box.lowerLeftY)
                            m.scale(box.width, box.height)
                        }
                    }
                    cs.saveGraphicsState()
                    cs.transform(m)
                    cs.drawImage(flattenedImg, 0f, 0f, 1f, 1f)
                    cs.restoreGraphicsState()
                }
            }
        } finally {
            if (mutableBmp != null && !mutableBmp.isRecycled) {
                mutableBmp.recycle()
            }
            if (rendered !== mutableBmp && !rendered.isRecycled) {
                rendered.recycle()
            }
        }
    }

    private fun redactOverlappingRasterImages(
        doc: PDDocument,
        page: PDPage,
        pdfRedactionRects: List<com.example.PdfRectBounds>
    ): RasterRedactionResult {
        val collection = collectImageInvocations(page, pdfRedactionRects)
        val invocations = collection.invocations
        if (invocations.isEmpty()) {
            return RasterRedactionResult(
                zeroedCount = 0,
                overlappingInlineImage = collection.overlappingInlineImage,
                decodeFailed = collection.collectionFailed
            )
        }

        val processedImages = IdentityHashMap<PDResources, MutableMap<COSName, PDImageXObject>>()
        var zeroedCount = 0
        var decodeFailed = collection.collectionFailed

        val byResource = LinkedHashMap<Pair<PDResources, COSName>, MutableList<ImageInvocation>>()
        for (inv in invocations) {
            val hits = pdfRedactionRects.any { it.intersects(inv.pdfBounds, tolerance = 0.5f) }
            if (hits) {
                byResource.getOrPut(inv.ownerResources to inv.resourceName) { mutableListOf() }.add(inv)
            }
        }

        for ((key, list) in byResource) {
            val (ownerRes, resName) = key
            val sampleInv = list.first()
            val pdImg = sampleInv.pdImage

            val srcBitmap = PdfBoxEngineRuntime.runWithJpxCodecGuard {
                runCatching { pdImg.image }.getOrNull()
            }
            if (srcBitmap == null) {
                decodeFailed = true
                continue
            }

            var mutableBmp: Bitmap? = null
            try {
                mutableBmp = srcBitmap.copy(Bitmap.Config.ARGB_8888, true)
                val bmp = mutableBmp
                if (bmp == null) {
                    decodeFailed = true
                    continue
                }
                val canvas = Canvas(bmp)
                val wipePaint = Paint().apply {
                    color = Color.BLACK
                    style = Paint.Style.FILL
                    isAntiAlias = false
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC)
                }

                var paintedAnyPixel = false
                for (inv in list) {
                    val m = inv.ctm
                    val a = m.scaleX
                    val b = m.shearY
                    val c = m.shearX
                    val d = m.scaleY
                    val e = m.translateX
                    val f = m.translateY
                    val det = a * d - b * c
                    if (abs(det) < 1e-6f) continue

                    for (rect in pdfRedactionRects) {
                        if (!rect.intersects(inv.pdfBounds, tolerance = 0.5f)) continue
                        val corners = listOf(
                            rect.minX to rect.minY,
                            rect.maxX to rect.minY,
                            rect.maxX to rect.maxY,
                            rect.minX to rect.maxY
                        )
                        var minU = Float.POSITIVE_INFINITY
                        var maxU = Float.NEGATIVE_INFINITY
                        var minV = Float.POSITIVE_INFINITY
                        var maxV = Float.NEGATIVE_INFINITY
                        for ((wx, wy) in corners) {
                            val dx = wx - e
                            val dy = wy - f
                            val u = (d * dx - c * dy) / det
                            val v = (a * dy - b * dx) / det
                            minU = minOf(minU, u)
                            maxU = maxOf(maxU, u)
                            minV = minOf(minV, v)
                            maxV = maxOf(maxV, v)
                        }

                        val clampU0 = minU.coerceIn(0f, 1f)
                        val clampU1 = maxU.coerceIn(0f, 1f)
                        val clampV0 = minV.coerceIn(0f, 1f)
                        val clampV1 = maxV.coerceIn(0f, 1f)
                        if (clampU1 <= clampU0 || clampV1 <= clampV0) continue

                        val pxLeft = (clampU0 * bmp.width)
                        val pxRight = (clampU1 * bmp.width)
                        val pxTop = ((1f - clampV1) * bmp.height)
                        val pxBottom = ((1f - clampV0) * bmp.height)
                        canvas.drawRect(pxLeft, pxTop, pxRight, pxBottom, wipePaint)
                        paintedAnyPixel = true
                        zeroedCount++
                    }
                }

                if (paintedAnyPixel) {
                    val useJpeg = "jpg".equals(pdImg.suffix, ignoreCase = true) &&
                        pdImg.cosObject.getItem(COSName.SMASK) == null &&
                        pdImg.cosObject.getItem(COSName.MASK) == null &&
                        !bmp.hasAlpha()
                    val replacementImg = if (useJpeg) {
                        JPEGFactory.createFromImage(doc, bmp, 0.90f)
                    } else {
                        LosslessFactory.createFromImage(doc, bmp)
                    }
                    ownerRes.put(resName, replacementImg)
                    processedImages.getOrPut(ownerRes) { mutableMapOf() }[resName] = replacementImg
                }
            } finally {
                if (mutableBmp != null && !mutableBmp.isRecycled) {
                    mutableBmp.recycle()
                }
                if (srcBitmap !== mutableBmp && !srcBitmap.isRecycled) {
                    srcBitmap.recycle()
                }
            }
        }
        return RasterRedactionResult(
            zeroedCount = zeroedCount,
            overlappingInlineImage = collection.overlappingInlineImage,
            decodeFailed = decodeFailed
        )
    }

    private fun boundsFromCtm(ctm: Matrix): com.example.PdfRectBounds {
        val p00 = ctm.transformPoint(0f, 0f)
        val p10 = ctm.transformPoint(1f, 0f)
        val p11 = ctm.transformPoint(1f, 1f)
        val p01 = ctm.transformPoint(0f, 1f)
        return com.example.PdfRectBounds(
            minX = minOf(p00.x, p10.x, p11.x, p01.x),
            minY = minOf(p00.y, p10.y, p11.y, p01.y),
            maxX = maxOf(p00.x, p10.x, p11.x, p01.x),
            maxY = maxOf(p00.y, p10.y, p11.y, p01.y)
        )
    }

    private fun collectImageInvocations(
        page: PDPage,
        pdfRedactionRects: List<com.example.PdfRectBounds>
    ): ImageCollectionResult {
        val list = mutableListOf<ImageInvocation>()
        val pageResources = page.resources ?: PDResources()
        var inlineOverlap = false

        val collector = object : PDFGraphicsStreamEngine(page) {
            private val resourceStack = ArrayDeque<PDResources>().apply { addLast(pageResources) }

            override fun processOperator(
                operator: com.tom_roush.pdfbox.contentstream.operator.Operator,
                operands: MutableList<COSBase>
            ) {
                if (operator.name == "Do" && operands.isNotEmpty()) {
                    val xObjName = operands[0] as? COSName ?: run {
                        super.processOperator(operator, operands)
                        return
                    }
                    val currentRes = resourceStack.lastOrNull() ?: pageResources
                    val xo = runCatching { currentRes.getXObject(xObjName) }.getOrNull()
                    if (xo is PDImageXObject) {
                        val ctm = graphicsState.currentTransformationMatrix.clone()
                        val bounds = boundsFromCtm(ctm)
                        list += ImageInvocation(xObjName, currentRes, xo, ctm, bounds)
                        return
                    } else if (xo is com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject) {
                        val formRes = xo.resources ?: currentRes
                        resourceStack.addLast(formRes)
                        try {
                            super.processOperator(operator, operands)
                        } finally {
                            resourceStack.removeLast()
                        }
                        return
                    }
                }
                super.processOperator(operator, operands)
            }

            override fun appendRectangle(p0: PointF, p1: PointF, p2: PointF, p3: PointF) {}
            override fun drawImage(pdImage: PDImage) {
                if (pdImage !is PDImageXObject) {
                    val bounds = boundsFromCtm(graphicsState.currentTransformationMatrix)
                    if (pdfRedactionRects.any { it.intersects(bounds, tolerance = 0.5f) }) {
                        inlineOverlap = true
                    }
                }
            }
            override fun clip(windingRule: Path.FillType) {}
            override fun moveTo(x: Float, y: Float) {}
            override fun lineTo(x: Float, y: Float) {}
            override fun curveTo(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) {}
            override fun getCurrentPoint(): PointF = PointF(0f, 0f)
            override fun closePath() {}
            override fun endPath() {}
            override fun strokePath() {}
            override fun fillPath(windingRule: Path.FillType) {}
            override fun fillAndStrokePath(windingRule: Path.FillType) {}
            override fun shadingFill(shadingName: COSName) {}
        }

        val walkResult = runCatching { collector.processPage(page) }
        return ImageCollectionResult(
            invocations = list,
            overlappingInlineImage = inlineOverlap,
            collectionFailed = walkResult.isFailure
        )
    }

    private fun removeOverlappingAnnotations(
        page: PDPage,
        pdfRedactionRects: List<com.example.PdfRectBounds>
    ): Int {
        val annots = runCatching { page.annotations }.getOrNull() ?: return 0
        if (annots.isEmpty()) return 0
        var removed = 0
        val kept = ArrayList<com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotation>(annots.size)
        for (annot in annots) {
            val rect = runCatching { annot.rectangle }.getOrNull()
            if (rect == null) {
                kept += annot
                continue
            }
            val aBounds = com.example.PdfRectBounds(rect.lowerLeftX, rect.lowerLeftY, rect.upperRightX, rect.upperRightY)
            val hits = pdfRedactionRects.any { it.intersects(aBounds, tolerance = 1f) }
            if (hits) {
                removed++
            } else {
                kept += annot
            }
        }
        if (removed > 0) {
            page.annotations = kept
        }
        return removed
    }

    private fun paintPermanentRedactionBars(
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        normRegions: List<PdfNormalizedRect>
    ) {
        val pageBox = page.cropBox ?: page.mediaBox
        PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
            cs.saveGraphicsState()
            cs.addRect(pageBox.lowerLeftX, pageBox.lowerLeftY, pageBox.width, pageBox.height)
            cs.clip()
            cs.setNonStrokingColor(0f, 0f, 0f)
            for (r in normRegions) {
                val c1 = geometry.toPdfPoint(PagePoint(r.left, r.top))
                val c2 = geometry.toPdfPoint(PagePoint(r.right, r.top))
                val c3 = geometry.toPdfPoint(PagePoint(r.right, r.bottom))
                val c4 = geometry.toPdfPoint(PagePoint(r.left, r.bottom))
                cs.moveTo(c1.x, c1.y)
                cs.lineTo(c2.x, c2.y)
                cs.lineTo(c3.x, c3.y)
                cs.lineTo(c4.x, c4.y)
                cs.closePath()
                cs.fill()
            }
            cs.restoreGraphicsState()
        }
    }
}
