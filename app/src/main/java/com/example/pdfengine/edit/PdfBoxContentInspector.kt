package com.example.pdfengine.edit

import android.content.Context
import android.net.Uri
import com.example.PdfEditableTextBlock
import com.example.PdfNormalizedRect
import com.example.PdfPageGeometry
import com.example.PdfPageInspectionResult
import com.example.PdfTextBlockEditability
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfBoxSecurityAndInspection
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import java.io.StringWriter
import kotlin.math.abs

/**
 * Inspects a single PDF page lazily to surface selectable, editable native text blocks and
 * diagnose raster/scanned-only pages without pre-loading all document pages into memory.
 */
internal object PdfBoxContentInspector {

    fun inspectPage(
        context: Context,
        pdfUri: Uri,
        pageNumber: Int
    ): PdfPageInspectionResult {
        return PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            require(pageNumber in 1..doc.numberOfPages) {
                "Page number $pageNumber out of range 1..${doc.numberOfPages}"
            }
            val page = doc.getPage(pageNumber - 1)
            val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)
            val displayW = geometry.displayWidth.coerceAtLeast(1f)
            val displayH = geometry.displayHeight.coerceAtLeast(1f)

            val rawLines = collectVisualLines(doc, page, pageNumber, displayW, displayH)
            val hasRasterImages = hasAnyImageXObject(page)
            val isLikelyScanned = rawLines.isEmpty() && hasRasterImages
            val limitationNotice = when {
                isLikelyScanned ->
                    "This page appears to be a scanned image with no selectable native PDF text. " +
                        "You can apply permanent redactions or add new text overlays."
                rawLines.isEmpty() ->
                    "No selectable native PDF text was detected on this page (text may be outlined as vector paths). " +
                        "You can add new text or redact regions."
                else -> null
            }

            PdfPageInspectionResult(
                pageNumber = pageNumber,
                textBlocks = rawLines,
                hasRasterImages = hasRasterImages,
                isLikelyScannedOrVectorOnly = rawLines.isEmpty(),
                limitationNotice = limitationNotice
            )
        }
    }

    private fun collectVisualLines(
        doc: PDDocument,
        page: PDPage,
        pageNumber: Int,
        displayW: Float,
        displayH: Float
    ): List<PdfEditableTextBlock> {
        val rawClusters = mutableListOf<TextLineCluster>()

        val stripper = object : PDFTextStripper() {
            init {
                startPage = pageNumber
                endPage = pageNumber
                sortByPosition = true
            }

            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                if (textPositions.isEmpty()) return

                // Break a visual stripper line into editable segments wherever a huge tabular horizontal gap appears
                var seg = mutableListOf<TextPosition>()
                var prevRight = Float.NaN

                fun commitSegment() {
                    if (seg.isEmpty()) return
                    val content = seg.joinToString("") { it.unicode.orEmpty() }.trim()
                    if (content.isNotEmpty()) {
                        val minX = seg.minOf { it.xDirAdj }
                        val maxX = seg.maxOf { it.xDirAdj + it.widthDirAdj.coerceAtLeast(1f) }
                        val avgBaseline = seg.map { it.yDirAdj }.average().toFloat()
                        val fontSize = seg.map {
                            val pt = it.fontSizeInPt
                            if (pt.isFinite() && pt in 4f..144f) pt else it.heightDir.coerceIn(6f, 72f)
                        }.average().toFloat()
                        val minTop = seg.minOf { it.yDirAdj - it.heightDir.coerceAtLeast(fontSize * 0.72f) }
                        val maxBottom = seg.maxOf { it.yDirAdj + fontSize * 0.22f }
                        val primaryFont = seg.firstNotNullOfOrNull { it.font }
                        val colorRgb = try {
                            graphicsState.nonStrokingColor.toRGB() and 0x00FFFFFF
                        } catch (_: Exception) {
                            0x111111
                        }
                        rawClusters += TextLineCluster(
                            text = content,
                            leftPt = minX,
                            topPt = minTop,
                            rightPt = maxX,
                            bottomPt = maxBottom,
                            baselinePt = avgBaseline,
                            fontSizePt = fontSize,
                            font = primaryFont,
                            colorRgb = colorRgb
                        )
                    }
                    seg = mutableListOf()
                }

                for (tp in textPositions) {
                    val x0 = tp.xDirAdj
                    val size = tp.fontSizeInPt.takeIf { it.isFinite() && it > 2f } ?: 11f
                    if (!prevRight.isNaN() && (x0 - prevRight) > size * 1.45f) {
                        commitSegment()
                    }
                    seg += tp
                    prevRight = x0 + tp.widthDirAdj.coerceAtLeast(0f)
                }
                commitSegment()
            }
        }

        try {
            stripper.writeText(doc, StringWriter())
        } catch (_: Exception) {
            return emptyList()
        }

        if (rawClusters.isEmpty()) return emptyList()

        // Sort visually top-to-bottom, left-to-right, and coalesce adjacent words on the same baseline if separated normally
        val sorted = rawClusters.sortedWith(compareBy<TextLineCluster> { it.baselinePt }.thenBy { it.leftPt })
        val merged = mutableListOf<TextLineCluster>()
        for (c in sorted) {
            val last = merged.lastOrNull()
            val gap = if (last != null) c.leftPt - last.rightPt else Float.MAX_VALUE
            val sameBaseline = last != null && abs(c.baselinePt - last.baselinePt) <= maxOf(last.fontSizePt, c.fontSizePt) * 0.4f
            if (last != null && sameBaseline && gap in -4f..(last.fontSizePt * 1.1f)) {
                val sep = if (gap > last.fontSizePt * 0.16f) " " else ""
                merged[merged.lastIndex] = last.copy(
                    text = last.text + sep + c.text,
                    leftPt = minOf(last.leftPt, c.leftPt),
                    topPt = minOf(last.topPt, c.topPt),
                    rightPt = maxOf(last.rightPt, c.rightPt),
                    bottomPt = maxOf(last.bottomPt, c.bottomPt)
                )
            } else {
                merged += c
            }
        }

        return merged.mapIndexed { idx, cluster ->
            val fontMeta = inspectFontMeta(cluster.font)
            val bounds = PdfNormalizedRect(
                left = (cluster.leftPt / displayW).coerceIn(0f, 1f),
                top = (cluster.topPt / displayH).coerceIn(0f, 1f),
                right = (cluster.rightPt / displayW).coerceIn(0f, 1f),
                bottom = (cluster.bottomPt / displayH).coerceIn(0f, 1f)
            ).normalized()

            PdfEditableTextBlock(
                id = "p${pageNumber}_b$idx",
                pageNumber = pageNumber,
                blockOrder = idx,
                bounds = bounds,
                baselineNormY = (cluster.baselinePt / displayH).coerceIn(0f, 1f),
                text = cluster.text,
                fontSizePt = cluster.fontSizePt.coerceIn(6f, 72f),
                isBold = fontMeta.isBold,
                isItalic = fontMeta.isItalic,
                colorArgb = (0xFF shl 24) or (cluster.colorRgb and 0xFFFFFF),
                fontName = fontMeta.cleanName,
                editability = if (fontMeta.isEmbeddedSubset) {
                    PdfTextBlockEditability.LIMITED_FONT_ENCODING
                } else {
                    PdfTextBlockEditability.EDITABLE
                }
            )
        }
    }

    private fun hasAnyImageXObject(page: PDPage): Boolean {
        val resources = page.resources ?: return false
        return try {
            for (name in resources.xObjectNames) {
                if (resources.isImageXObject(name)) return true
                val xo = resources.getXObject(name)
                if (xo is PDImageXObject) return true
                if (xo.cosObject.getCOSName(COSName.SUBTYPE) == COSName.FORM) {
                    val nestedRes = (xo as? com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject)?.resources
                    if (nestedRes != null && nestedRes.xObjectNames.any { nestedRes.isImageXObject(it) }) {
                        return true
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private data class FontInspectionMeta(
        val cleanName: String,
        val isBold: Boolean,
        val isItalic: Boolean,
        val isEmbeddedSubset: Boolean
    )

    private fun inspectFontMeta(font: PDFont?): FontInspectionMeta {
        val rawName = font?.name.orEmpty()
        val isSubset = rawName.length > 7 && rawName[6] == '+'
        val cleanName = rawName.substringAfter('+', rawName).ifBlank { "Helvetica" }
        val desc = runCatching { font?.fontDescriptor }.getOrNull()
        val isBold = desc?.isForceBold == true ||
            (desc?.fontWeight ?: 0f) >= 600f ||
            BOLD_REGEX.containsMatchIn(cleanName)
        val isItalic = desc?.isItalic == true ||
            abs(desc?.italicAngle ?: 0f) > 1f ||
            ITALIC_REGEX.containsMatchIn(cleanName)
        return FontInspectionMeta(cleanName, isBold, isItalic, isSubset)
    }

    private data class TextLineCluster(
        val text: String,
        val leftPt: Float,
        val topPt: Float,
        val rightPt: Float,
        val bottomPt: Float,
        val baselinePt: Float,
        val fontSizePt: Float,
        val font: PDFont?,
        val colorRgb: Int
    )

    private val BOLD_REGEX = Regex("(?i)(bold|black|heavy|semibold|demi)")
    private val ITALIC_REGEX = Regex("(?i)(italic|oblique)")
}
