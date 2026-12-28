package com.example.pdfengine.edit

import android.content.Context
import android.graphics.Color
import android.net.Uri
import com.example.PageAnnotationSet
import com.example.PagePoint
import com.example.PdfContentOperation
import com.example.PdfEditExportResult
import com.example.PdfNormalizedRect
import com.example.PdfPageGeometry
import com.example.PdfPageInspectionResult
import com.example.PdfRedactionRegion
import com.example.pdfengine.PdfBoxEngineRuntime
import com.example.pdfengine.PdfBoxSecurityAndInspection
import com.example.pdfengine.PdfBoxStamping
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream.AppendMode
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import java.io.FileNotFoundException
import java.io.OutputStream

/**
 * Coordinates atomic genuine PDF content edits (text replacement, text deletion, new native text
 * insertion), permanent redactions, and vector overlay annotations into a new non-destructive PDF.
 */
internal object PdfBoxDocumentEditCoordinator {

    fun inspectPage(
        context: Context,
        pdfUri: Uri,
        pageNumber: Int
    ): PdfPageInspectionResult = PdfBoxContentInspector.inspectPage(context, pdfUri, pageNumber)

    fun exportEditedPdf(
        context: Context,
        pdfUri: Uri,
        contentOperations: List<PdfContentOperation>,
        redactions: List<PdfRedactionRegion>,
        annotationsByPage: Map<Int, PageAnnotationSet>,
        outputStream: OutputStream,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): PdfEditExportResult {
        val nonEmptyAnnotations = annotationsByPage.filterValues { !it.isEmpty }
        if (contentOperations.isEmpty() && redactions.isEmpty() && nonEmptyAnnotations.isEmpty()) {
            onProgress(0.45f, "Copying PDF...")
            val input = context.contentResolver.openInputStream(pdfUri)
                ?: throw FileNotFoundException("Failed to open input stream")
            input.use { PdfBoxEngineRuntime.copyStreamInterruptibly(it, outputStream) }
            onProgress(0.95f, "Finalizing PDF...")
            return PdfEditExportResult(0, 0, 0, 0, 0, 0, 0, 0, false)
        }

        onProgress(0.10f, "Opening PDF...")
        return PdfBoxEngineRuntime.withLoadedDocument(context, pdfUri) { doc, _ ->
            val totalDocPages = doc.numberOfPages
            val affectedPages = sortedSetOf<Int>()
            contentOperations.forEach { op ->
                require(op.pageNumber in 1..totalDocPages) { "Edit page ${op.pageNumber} is out of range" }
                affectedPages += op.pageNumber
            }
            redactions.forEach { r ->
                require(r.pageNumber in 1..totalDocPages) { "Redaction page ${r.pageNumber} is out of range" }
                affectedPages += r.pageNumber
            }
            nonEmptyAnnotations.keys.forEach { p ->
                require(p in 1..totalDocPages) { "Annotation page $p is out of range" }
                affectedPages += p
            }

            val totalAffected = affectedPages.size.coerceAtLeast(1)
            var processed = 0
            var replacedCount = 0
            var deletedCount = 0
            var insertedCount = 0
            var redactionTextOpsRemoved = 0
            var redactionImageRegionsZeroed = 0
            var redactionAnnotationsRemoved = 0
            val warnings = mutableListOf<String>()

            for (pageNumber in affectedPages) {
                PdfBoxEngineRuntime.checkNotInterrupted()
                val page = doc.getPage(pageNumber - 1)
                val geometry = PdfBoxSecurityAndInspection.pageGeometryOf(page)

                val pageOps = contentOperations.filter { it.pageNumber == pageNumber }
                val pageRedactions = redactions.filter { it.pageNumber == pageNumber }
                val pageAnnots = nonEmptyAnnotations[pageNumber]

                // 1. Strip deleted/replaced text blocks cleanly from existing PDF content stream
                val textRemovalBounds = pageOps.mapNotNull { op ->
                    when (op) {
                        is PdfContentOperation.DeleteText -> {
                            deletedCount++
                            expandRemovalRectSlightly(op.originalBounds)
                        }
                        is PdfContentOperation.ReplaceText -> {
                            replacedCount++
                            expandRemovalRectSlightly(op.originalBounds)
                        }
                        is PdfContentOperation.InsertText -> null
                    }
                }
                if (textRemovalBounds.isNotEmpty()) {
                    val textStats = PdfBoxContentStreamRewriter.rewritePageAndForms(
                        doc = doc,
                        page = page,
                        geometry = geometry,
                        removalRects = textRemovalBounds,
                        stripInteriorPathsRects = emptyList()
                    )
                    if (!textStats.modified) {
                        warnings += "Page $pageNumber: Some targeted text could not be matched cleanly in the content stream."
                    }
                }

                // 2. Write replacement & newly inserted native text onto the page
                val textWrites = pageOps.filter {
                    (it is PdfContentOperation.ReplaceText && it.newText.isNotEmpty()) ||
                        (it is PdfContentOperation.InsertText && it.text.isNotEmpty())
                }
                if (textWrites.isNotEmpty()) {
                    for (op in textWrites) {
                        when (op) {
                            is PdfContentOperation.ReplaceText -> {
                                drawNativePdfText(
                                    context = context,
                                    doc = doc,
                                    page = page,
                                    geometry = geometry,
                                    text = op.newText,
                                    normX = op.originalBounds.left,
                                    baselineNormY = op.baselineNormY,
                                    fontSizePt = op.fontSizePt,
                                    isBold = op.isBold,
                                    colorArgb = op.colorArgb
                                )
                            }
                            is PdfContentOperation.InsertText -> {
                                insertedCount++
                                val safeDisplayH = geometry.displayHeight.coerceAtLeast(1f)
                                drawNativePdfText(
                                    context = context,
                                    doc = doc,
                                    page = page,
                                    geometry = geometry,
                                    text = op.text,
                                    normX = op.position.x,
                                    baselineNormY = (op.position.y + op.fontSizePt / safeDisplayH).coerceIn(0f, 1f),
                                    fontSizePt = op.fontSizePt,
                                    isBold = op.isBold,
                                    colorArgb = op.colorArgb
                                )
                            }
                            is PdfContentOperation.DeleteText -> Unit
                        }
                    }
                }

                // 3. Stamp vector annotations (strokes, shapes, floating text notes)
                if (pageAnnots != null) {
                    PdfBoxStamping.stampSinglePageAnnotations(context, doc, page, geometry, pageAnnots)
                }

                // 4. Apply permanent redactions LAST so redactions remove any overlapping text/image/annotation
                if (pageRedactions.isNotEmpty()) {
                    val rStats = PdfBoxRedactionEngine.applyPermanentRedactionsToPage(
                        doc = doc,
                        page = page,
                        geometry = geometry,
                        regions = pageRedactions
                    )
                    redactionTextOpsRemoved += rStats.textOperatorsRemoved
                    redactionImageRegionsZeroed += rStats.imageRegionsZeroed
                    redactionAnnotationsRemoved += rStats.annotationsRemoved
                }

                processed++
                val frac = 0.16f + 0.72f * (processed.toFloat() / totalAffected.toFloat())
                onProgress(frac, "Applying edits ($processed/$totalAffected)...")
            }

            // 5. Sanitize document metadata & XMP if any redaction occurred
            val metadataSanitized = if (redactions.isNotEmpty()) {
                PdfBoxRedactionEngine.sanitizeDocumentMetadata(doc)
                true
            } else {
                false
            }

            onProgress(0.94f, "Saving edited PDF...")
            PdfBoxEngineRuntime.withScratchOutput(context, outputStream, prefix = "edited_v2_") { stagedOut, _ ->
                doc.save(stagedOut)
            }
            onProgress(0.98f, "Finalizing PDF...")

            PdfEditExportResult(
                pagesModified = affectedPages.size,
                textBlocksReplaced = replacedCount,
                textBlocksDeleted = deletedCount,
                textBlocksInserted = insertedCount,
                redactionsApplied = redactions.size,
                redactedTextOperatorsRemoved = redactionTextOpsRemoved,
                redactedImageRegionsZeroed = redactionImageRegionsZeroed,
                redactedAnnotationsRemoved = redactionAnnotationsRemoved,
                metadataSanitized = metadataSanitized,
                warnings = warnings.distinct()
            )
        }
    }

    private fun expandRemovalRectSlightly(bounds: PdfNormalizedRect): PdfNormalizedRect {
        val n = bounds.normalized()
        // Narrow vertical slack keeps neighboring lines safe while catching descenders/ascenders
        return PdfNormalizedRect(
            left = (n.left - 0.002f).coerceIn(0f, 1f),
            top = (n.top - 0.001f).coerceIn(0f, 1f),
            right = (n.right + 0.002f).coerceIn(0f, 1f),
            bottom = (n.bottom + 0.001f).coerceIn(0f, 1f)
        )
    }

    private fun drawNativePdfText(
        context: Context,
        doc: PDDocument,
        page: PDPage,
        geometry: PdfPageGeometry,
        text: String,
        normX: Float,
        baselineNormY: Float,
        fontSizePt: Float,
        isBold: Boolean,
        colorArgb: Int
    ) {
        val font = PdfBoxEngineRuntime.resolvePdfFont(context, doc, text, bold = isBold)
        val safeSize = fontSizePt.coerceIn(6f, 72f)
        val safeDisplayH = geometry.displayHeight.coerceAtLeast(1f)
        val lineStepNorm = (safeSize * 1.25f) / safeDisplayH
        val lines = text.split(Regex("\\r\\n|\\n|\\r"))
        val opacity = (Color.alpha(colorArgb) / 255f).coerceIn(0.05f, 1f)
        val gState = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = opacity }

        val pageBox = page.cropBox ?: page.mediaBox
        PDPageContentStream(doc, page, AppendMode.APPEND, true, true).use { cs ->
            cs.saveGraphicsState()
            cs.addRect(pageBox.lowerLeftX, pageBox.lowerLeftY, pageBox.width, pageBox.height)
            cs.clip()
            cs.setGraphicsStateParameters(gState)
            cs.beginText()
            cs.setFont(font, safeSize)
            cs.setNonStrokingColor(
                Color.red(colorArgb) / 255f,
                Color.green(colorArgb) / 255f,
                Color.blue(colorArgb) / 255f
            )
            lines.forEachIndexed { idx, rawLine ->
                val filtered = PdfBoxEngineRuntime.filterEncodableText(font, rawLine)
                val baseline = PagePoint(
                    x = normX.coerceIn(0f, 0.98f),
                    y = (baselineNormY + idx * lineStepNorm).coerceIn(0f, 0.99f)
                )
                val matrix = geometry.textMatrixFor(baseline)
                cs.setTextMatrix(Matrix(matrix.a, matrix.b, matrix.c, matrix.d, matrix.x, matrix.y))
                if (filtered.isNotEmpty()) {
                    cs.showText(filtered)
                }
            }
            cs.endText()
            cs.restoreGraphicsState()
        }
    }
}
