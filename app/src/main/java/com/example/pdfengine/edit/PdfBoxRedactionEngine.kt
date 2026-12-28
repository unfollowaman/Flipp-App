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
import com.tom_roush.pdfbox.util.Matrix
import java.util.IdentityHashMap
import kotlin.math.abs

/**
 * Performs genuine permanent PDF redaction on a single [PDPage] at a time:
 * 1. Strips intersecting text operators (`Tj`/`TJ`/`'`/`"`) and interior vector paths from page
 *    and Form XObject content streams.
 * 2. Permanently zeros/overwrites intersecting pixels inside embedded raster image XObjects at
 *    the pixel level (re-encoding isolated page resources so unredacted pages remain unaffected).
 * 3. Removes overlapping PDF annotations (`/Annots`) and cached page thumbnails (`/Thumb`).
 * 4. Draws solid opaque black redaction bars AFTER physical content removal.
 * 5. Sanitizes document-level Info dictionary, XMP `/Metadata`, and `/PieceInfo` when redactions
 *    are applied so removed secrets cannot leak via document properties.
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
        val imageRegionsZeroed = redactOverlappingRasterImages(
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

        // Step 4: Drop cached page thumbnail & PieceInfo that could retain pre-redaction pixels/data
        page.cosObject.removeItem(COSName.THUMB)
        page.cosObject.removeItem(COSName.PIECE_INFO)

        // Step 5: Paint opaque solid black redaction indicator bars AFTER underlying content is gone
        paintPermanentRedactionBars(doc, page, geometry, normRegions)

        return PageRedactionStats(
            textOperatorsRemoved = streamStats.textOperatorsAffected,
            imageRegionsZeroed = imageRegionsZeroed,
            annotationsRemoved = annotationsRemoved
        )
    }

    fun sanitizeDocumentMetadata(doc: PDDocument) {
        val cleanInfo = PDDocumentInformation()
        cleanInfo.producer = "Flipp Offline PDF"
        cleanInfo.creator = "Flipp"
        doc.documentInformation = cleanInfo
        doc.documentCatalog.metadata = null
        doc.documentCatalog.cosObject.removeItem(COSName.METADATA)
        doc.documentCatalog.cosObject.removeItem(COSName.PIECE_INFO)
    }

    private fun redactOverlappingRasterImages(
        doc: PDDocument,
        page: PDPage,
        pdfRedactionRects: List<com.example.PdfRectBounds>
    ): Int {
        val invocations = collectImageInvocations(page)
        if (invocations.isEmpty()) return 0

        val processedImages = IdentityHashMap<PDResources, MutableMap<COSName, PDImageXObject>>()
        var zeroedCount = 0

        // Group invocations by (ownerResources, resourceName) so a raster image hit by multiple boxes gets all of them zeroed once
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
            } ?: continue

            var mutableBmp: Bitmap? = null
            try {
                mutableBmp = srcBitmap.copy(Bitmap.Config.ARGB_8888, true)
                val bmp = mutableBmp ?: continue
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
                    // Map unit square [0,1]x[0,1] -> PDF world via CTM affine matrix
                    // worldX = a*u + c*v + e ; worldY = b*u + d*v + f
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

                        // Clamp to image unit square [0, 1] x [0, 1]; v=1 is top of bitmap (y=0)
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
                    // Isolate modified image XObject inside ownerRes without mutating shared underlying COSStream
                    ownerRes.put(resName, replacementImg)
                    processedImages.getOrPut(ownerRes) { mutableMapOf() }[resName] = replacementImg
                }
            } finally {
                if (mutableBmp != null && !mutableBmp.isRecycled) {
                    mutableBmp.recycle()
                }
            }
        }
        return zeroedCount
    }

    private fun collectImageInvocations(page: PDPage): List<ImageInvocation> {
        val list = mutableListOf<ImageInvocation>()
        val pageResources = page.resources ?: return emptyList()

        // Walk page and map each Do image XObject to its ownerResources + COSName + CTM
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
                        val p00 = ctm.transformPoint(0f, 0f)
                        val p10 = ctm.transformPoint(1f, 0f)
                        val p11 = ctm.transformPoint(1f, 1f)
                        val p01 = ctm.transformPoint(0f, 1f)
                        val bounds = com.example.PdfRectBounds(
                            minX = minOf(p00.x, p10.x, p11.x, p01.x),
                            minY = minOf(p00.y, p10.y, p11.y, p01.y),
                            maxX = maxOf(p00.x, p10.x, p11.x, p01.x),
                            maxY = maxOf(p00.y, p10.y, p11.y, p01.y)
                        )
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
            override fun drawImage(pdImage: PDImage) {}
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

        runCatching { collector.processPage(page) }
        return list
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
