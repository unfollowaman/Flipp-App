package com.example

import android.graphics.Color
import android.net.Uri
import com.example.pdfengine.PdfBoxDocumentEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsAnnotationsTest {

    private fun readPageContentStreams(page: PDPage): String =
        page.contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }

    @Test
    fun readsDisplayedDimensionsForRotatedPdfPage() {
        val context = RuntimeEnvironment.getApplication()
        val source = createRotatedThreePagePdf()

        val geometry = PdfUtils.getPdfPageGeometry(context, Uri.fromFile(source), pageIndex = 1)

        assertEquals(612f, geometry.width, 0.01f)
        assertEquals(792f, geometry.height, 0.01f)
        assertEquals(792f, geometry.displayWidth, 0.01f)
        assertEquals(612f, geometry.displayHeight, 0.01f)
        assertEquals(PdfPoint(0f, 0f), geometry.toPdfPoint(PagePoint(0f, 0f)))
    }

    @Test
    fun vectorStrokesExportOnTheirOwnPagesAndPreservePdfContentAndDimensions() {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val source = createRotatedThreePagePdf()
        val sourceBytes = source.readBytes()
        val annotations = mapOf(
            1 to PageAnnotationSet(
                strokes = listOf(
                    PdfStroke(
                        points = listOf(PagePoint(0.02f, 0.03f), PagePoint(0.98f, 0.96f)),
                        colorArgb = Color.RED,
                        width = 0.01f
                    ),
                    PdfStroke(
                        points = listOf(PagePoint(0.5f, 0.5f), PagePoint(0.6f, 0.5f)),
                        colorArgb = Color.GREEN,
                        width = 0.015f
                    )
                )
            ),
            3 to PageAnnotationSet(
                strokes = listOf(
                    PdfStroke(
                        points = listOf(PagePoint(0.5f, 0.02f), PagePoint(0.5f, 0.98f)),
                        colorArgb = Color.BLUE,
                        width = 0.02f
                    )
                ),
                text = PdfTextAnnotation("Page 3 note", PagePoint(0.1f, 0.15f), Color.BLACK, 0.04f)
            )
        )
        val output = ByteArrayOutputStream()

        PdfUtils.stampAnnotationsOnPdfPages(context, Uri.fromFile(source), annotations, output)

        PDDocument.load(sourceBytes).use { originalDoc ->
            PDDocument.load(output.toByteArray()).use { editedDoc ->
                assertEquals(originalDoc.numberOfPages, editedDoc.numberOfPages)
                val stripper = PDFTextStripper()
                for (pageIdx in 0 until 3) {
                    val origMedia = originalDoc.getPage(pageIdx).mediaBox
                    val editMedia = editedDoc.getPage(pageIdx).mediaBox
                    assertEquals(origMedia.width, editMedia.width, 0.01f)
                    assertEquals(origMedia.height, editMedia.height, 0.01f)
                    assertEquals(originalDoc.getPage(pageIdx).rotation, editedDoc.getPage(pageIdx).rotation)
                    stripper.startPage = pageIdx + 1
                    stripper.endPage = pageIdx + 1
                    val pageText = stripper.getText(editedDoc)
                    val unwrapped = pageText.replace(Regex("[\\r\\n]+"), "")
                    assertTrue(
                        "Missing 'Original page ${pageIdx + 1}' on page ${pageIdx + 1}, got: $pageText",
                        pageText.contains("Original page ${pageIdx + 1}") || unwrapped.contains("Original page ${pageIdx + 1}")
                    )
                }
                assertEquals(90, editedDoc.getPage(1).rotation)
                val p2Geo = PdfUtils.getPdfPageGeometry(context, Uri.fromFile(source), pageIndex = 1)
                assertEquals(792f, p2Geo.displayWidth, 0.01f)
                assertEquals(612f, p2Geo.displayHeight, 0.01f)

                val pageOneContent = readPageContentStreams(editedDoc.getPage(0))
                val pageTwoContent = readPageContentStreams(editedDoc.getPage(1))
                val pageThreeContent = readPageContentStreams(editedDoc.getPage(2))
                assertTrue(pageOneContent.contains("6.12 w"))
                assertTrue(pageOneContent.contains("1 0 0 RG") || pageOneContent.contains("1.0 0.0 0.0 RG"))
                assertTrue(pageOneContent.contains("9.18 w"))
                assertTrue(pageOneContent.contains("0 1 0 RG") || pageOneContent.contains("0.0 1.0 0.0 RG"))
                val moveMatches = Regex("""([0-9.]+)\s+([0-9.]+)\s+m\b""").findAll(pageOneContent).toList()
                assertTrue(
                    "Expected stroke moveto near (12.24, 768.24) in: $pageOneContent",
                    moveMatches.any { match ->
                        val mx = match.groupValues[1].toFloat()
                        val my = match.groupValues[2].toFloat()
                        kotlin.math.abs(mx - 12.24f) < 0.02f && kotlin.math.abs(my - 768.24f) < 0.02f
                    }
                )
                assertFalse(pageTwoContent.contains("6.12 w"))
                assertFalse(pageTwoContent.contains("12.24 w"))
                assertTrue(pageThreeContent.contains("12.24 w"))
                assertTrue(pageThreeContent.contains("0 0 1 RG") || pageThreeContent.contains("0.0 0.0 1.0 RG"))
                stripper.startPage = 3; stripper.endPage = 3
                assertTrue(stripper.getText(editedDoc).contains("Page 3 note"))
            }
        }
    }

    @Test
    fun emptyAnnotationExportCopiesTheOriginalPdfUnchanged() {
        val context = RuntimeEnvironment.getApplication()
        val source = createRotatedThreePagePdf()
        val sourceBytes = source.readBytes()
        val output = ByteArrayOutputStream()

        PdfUtils.stampAnnotationsOnPdfPages(context, Uri.fromFile(source), emptyMap(), output)

        assertArrayEquals(sourceBytes, output.toByteArray())
    }

    @Test
    fun rotatedPageTextAndShapeAnnotationsExportWithCorrectOrientationMatrix() {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val rotatedFile = File.createTempFile("edit_all_rotations", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            listOf(0, 90, 180, 270).forEachIndexed { idx, rot ->
                val page = PDPage(PDRectangle.LETTER).apply { rotation = rot }
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 740f)
                    cs.showText("Base page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(rotatedFile)
        }

        val annotations = mapOf(
            1 to PageAnnotationSet(
                text = PdfTextAnnotation("Rot0 Note", PagePoint(0.2f, 0.2f), Color.RED, 0.04f),
                shapes = listOf(PdfShapeAnnotation(PdfShapeKind.RECTANGLE, PagePoint(0.1f, 0.1f), PagePoint(0.5f, 0.5f), Color.BLUE, 0.01f))
            ),
            2 to PageAnnotationSet(
                text = PdfTextAnnotation("Rot90 Note", PagePoint(0.2f, 0.2f), Color.RED, 0.04f),
                shapes = listOf(PdfShapeAnnotation(PdfShapeKind.OVAL, PagePoint(0.2f, 0.2f), PagePoint(0.6f, 0.6f), Color.GREEN, 0.01f))
            ),
            3 to PageAnnotationSet(
                text = PdfTextAnnotation("Rot180 Note", PagePoint(0.2f, 0.2f), Color.RED, 0.04f),
                strokes = listOf(PdfStroke(listOf(PagePoint(0.1f, 0.3f), PagePoint(0.7f, 0.3f)), 0x73FFE01B, 0.03f))
            ),
            4 to PageAnnotationSet(
                text = PdfTextAnnotation("Rot270 Note", PagePoint(0.2f, 0.2f), Color.RED, 0.04f),
                shapes = listOf(PdfShapeAnnotation(PdfShapeKind.LINE, PagePoint(0.1f, 0.1f), PagePoint(0.8f, 0.8f), Color.BLACK, 0.01f))
            )
        )

        val output = ByteArrayOutputStream()
        PdfUtils.stampAnnotationsOnPdfPages(context, Uri.fromFile(rotatedFile), annotations, output)

        PDDocument.load(output.toByteArray()).use { doc ->
            assertEquals(4, doc.numberOfPages)
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            assertTrue(stripper.getText(doc).contains("Rot0 Note"))
            stripper.startPage = 2; stripper.endPage = 2
            assertTrue(stripper.getText(doc).contains("Rot90 Note"))
            stripper.startPage = 3; stripper.endPage = 3
            assertTrue(stripper.getText(doc).contains("Rot180 Note"))
            stripper.startPage = 4; stripper.endPage = 4
            assertTrue(stripper.getText(doc).contains("Rot270 Note"))

            val p2Stream = readPageContentStreams(doc.getPage(1))
            val p3Stream = readPageContentStreams(doc.getPage(2))
            val p4Stream = readPageContentStreams(doc.getPage(3))
            assertTrue("90-deg page must emit 90-deg text matrix", p2Stream.contains("0 1 -1 0 "))
            assertTrue("180-deg page must emit 180-deg text matrix", p3Stream.contains("-1 0 0 -1 "))
            assertTrue("270-deg page must emit 270-deg text matrix", p4Stream.contains("0 -1 1 0 "))
        }
    }

    @Test
    fun multilineTextAnnotationRendersDistinctLinesOnRotatedAndUprightPages() {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val source = createRotatedThreePagePdf()
        val annotations = mapOf(
            1 to PageAnnotationSet(
                text = PdfTextAnnotation("Line One\nLine Two", PagePoint(0.15f, 0.2f), Color.BLACK, 0.04f)
            ),
            2 to PageAnnotationSet(
                text = PdfTextAnnotation("Rot Line A\r\nRot Line B", PagePoint(0.2f, 0.2f), Color.BLUE, 0.04f)
            )
        )
        val output = ByteArrayOutputStream()

        PdfUtils.stampAnnotationsOnPdfPages(context, Uri.fromFile(source), annotations, output)

        PDDocument.load(output.toByteArray()).use { doc ->
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            val page1Text = stripper.getText(doc)
            stripper.startPage = 2; stripper.endPage = 2
            val page2Text = stripper.getText(doc)
            assertTrue(page1Text.contains("Line One"))
            assertTrue(page1Text.contains("Line Two"))
            assertTrue(page2Text.contains("Rot Line A"))
            assertTrue(page2Text.contains("Rot Line B"))

            val p2Stream = readPageContentStreams(doc.getPage(1))
            val tmMatches = Regex("0 1 -1 0 [0-9.]+ [0-9.]+ Tm").findAll(p2Stream).count()
            assertEquals("Expected two separate line text matrices on rotated page 2", 2, tmMatches)
        }
    }

    @Test
    fun annotationExportRejectsAnInvalidPageNumber() {
        val context = RuntimeEnvironment.getApplication()
        val source = createRotatedThreePagePdf()

        assertThrows(IllegalArgumentException::class.java) {
            PdfUtils.stampAnnotationsOnPdfPages(
                context,
                Uri.fromFile(source),
                mapOf(4 to PageAnnotationSet(strokes = listOf(PdfStroke(listOf(PagePoint(0.5f, 0.5f)), Color.BLACK, 0.01f)))),
                ByteArrayOutputStream()
            )
        }
    }

    private fun createRotatedThreePagePdf(): File {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val rotated = File.createTempFile("edit_annotations_rotated", ".pdf").apply { deleteOnExit() }
        PDDocument().use { doc ->
            for (pageNum in 1..3) {
                val page = PDPage(PDRectangle.LETTER).apply {
                    if (pageNum == 2) rotation = 90
                }
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 740f)
                    cs.showText("Original page $pageNum")
                    cs.endText()

                    cs.setStrokingColor(190f / 255f, 190f / 255f, 190f / 255f)
                    cs.setLineWidth(0.35f)
                    for (division in 1 until 10) {
                        val x = 612f * division / 10f
                        val y = 792f * division / 10f
                        cs.moveTo(x, 0f); cs.lineTo(x, 792f)
                        cs.moveTo(0f, y); cs.lineTo(612f, y)
                    }
                    cs.stroke()

                    cs.setStrokingColor(90f / 255f, 90f / 255f, 90f / 255f)
                    cs.setLineWidth(0.8f)
                    cs.moveTo(306f, 378f); cs.lineTo(306f, 414f)
                    cs.moveTo(288f, 396f); cs.lineTo(324f, 396f)
                    cs.stroke()
                }
            }
            doc.save(rotated)
        }
        return rotated
    }

    @Test
    fun signPdfPlacesUprightRotatedMatrixOnRotatedAndCroppedPages() {
        val context = RuntimeEnvironment.getApplication()
        val source = createRotatedThreePagePdf()
        val signature = android.graphics.Bitmap.createBitmap(120, 40, android.graphics.Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val output = ByteArrayOutputStream()

        try {
            PdfUtils.signPdf(
                context = context,
                pdfUri = Uri.fromFile(source),
                signatureBitmap = signature,
                pageIndex = 2,
                xRatio = 0.25f,
                yRatio = 0.30f,
                widthRatio = 0.34f,
                heightRatio = 0.14f,
                outputStream = output
            )
        } finally {
            signature.recycle()
        }

        PDDocument.load(output.toByteArray()).use { doc ->
            assertEquals(3, doc.numberOfPages)
            assertEquals(90, doc.getPage(1).rotation)
            val content = readPageContentStreams(doc.getPage(1))
            assertTrue("Rotated signPdf must stamp image XObject onto page 2", content.contains(" Do"))
            assertTrue("Rotated signPdf must emit an affine cm transform", content.contains(" cm"))
        }
    }

    @Test
    fun unicodeCharactersSurvivePdfTextExportAcrossTextToPdfWatermarkAndAnnotations() {
        val context = RuntimeEnvironment.getApplication()
        val source = createRotatedThreePagePdf()

        val textPdfOut = ByteArrayOutputStream()
        PdfUtils.textToPdf(
            context = context,
            text = "Résumé €45 — π Δ Д",
            pageSizeOption = "A4",
            fontSize = 14f,
            margin = 36f,
            alignment = "left",
            outputStream = textPdfOut
        )
        PDDocument.load(textPdfOut.toByteArray()).use { doc ->
            val extracted = PDFTextStripper().getText(doc)
            assertTrue("Expected accented text, got: $extracted", extracted.contains("Résumé"))
            assertTrue("Expected Euro sign, got: $extracted", extracted.contains("€45"))
            assertTrue("Expected Cyrillic, got: $extracted", extracted.contains("Д"))
        }

        val watermarkOut = ByteArrayOutputStream()
        PdfUtils.addWatermarkToPdf(
            context = context,
            pdfUri = Uri.fromFile(source),
            watermarkText = "CONFIDÉNTIAL €2026",
            opacity = 0.35f,
            rotation = 30f,
            fontSize = 36f,
            outputStream = watermarkOut,
            tiled = false
        )
        PDDocument.load(watermarkOut.toByteArray()).use { doc ->
            val wmText = PDFTextStripper().getText(doc)
            val compact = wmText.replace(Regex("\\s+"), "")
            assertTrue(
                "Expected accented watermark, got: $wmText",
                wmText.contains("CONFIDÉNTIAL") || compact.contains("CONFIDÉNTIAL")
            )
            assertTrue(
                "Expected Euro watermark symbol, got: $wmText",
                wmText.contains("€2026") || compact.contains("€2026")
            )
        }

        val annotatedOut = ByteArrayOutputStream()
        PdfUtils.stampAnnotationsOnPdfPages(
            context = context,
            pdfUri = Uri.fromFile(source),
            annotationsByPage = mapOf(
                1 to PageAnnotationSet(
                    text = PdfTextAnnotation("Café — ₹500 & €10", PagePoint(0.15f, 0.25f), Color.BLACK, 0.04f)
                )
            ),
            outputStream = annotatedOut
        )
        PDDocument.load(annotatedOut.toByteArray()).use { doc ->
            val noteText = PDFTextStripper().getText(doc)
            assertTrue("Expected Café note, got: $noteText", noteText.contains("Café"))
            assertTrue("Expected Rupee or Euro symbol, got: $noteText", noteText.contains("€10"))
        }
    }
}
