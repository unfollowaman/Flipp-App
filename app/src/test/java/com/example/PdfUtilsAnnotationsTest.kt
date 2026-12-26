package com.example

import android.graphics.Color
import android.net.Uri
import com.itextpdf.text.BaseColor
import com.itextpdf.text.Document
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfNumber
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfStamper
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.PdfName
import com.itextpdf.text.pdf.parser.PdfTextExtractor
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
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsAnnotationsTest {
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

        val originalReader = PdfReader(sourceBytes)
        val editedReader = PdfReader(output.toByteArray())
        try {
            assertEquals(originalReader.numberOfPages, editedReader.numberOfPages)
            for (page in 1..3) {
                assertEquals(originalReader.getPageSize(page), editedReader.getPageSize(page))
                assertEquals(originalReader.getPageRotation(page), editedReader.getPageRotation(page))
                assertTrue(PdfTextExtractor.getTextFromPage(editedReader, page).contains("Original page $page"))
            }
            assertEquals(90, editedReader.getPageRotation(2))
            assertEquals(792f, editedReader.getPageSizeWithRotation(2).width, 0.01f)
            assertEquals(612f, editedReader.getPageSizeWithRotation(2).height, 0.01f)

            val pageOneContent = String(editedReader.getPageContent(1), Charsets.ISO_8859_1)
            val pageTwoContent = String(editedReader.getPageContent(2), Charsets.ISO_8859_1)
            val pageThreeContent = String(editedReader.getPageContent(3), Charsets.ISO_8859_1)
            assertTrue(pageOneContent.contains("6.12 w"))
            assertTrue(pageOneContent.contains("1 0 0 RG"))
            assertTrue(pageOneContent.contains("9.18 w"))
            assertTrue(pageOneContent.contains("0 1 0 RG"))
            assertTrue(pageOneContent.contains("12.24 768.24 m"))
            assertFalse(pageTwoContent.contains("6.12 w"))
            assertFalse(pageTwoContent.contains("12.24 w"))
            assertTrue(pageThreeContent.contains("12.24 w"))
            assertTrue(pageThreeContent.contains("0 0 1 RG"))
            assertTrue(PdfTextExtractor.getTextFromPage(editedReader, 3).contains("Page 3 note"))
        } finally {
            originalReader.close()
            editedReader.close()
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
        val source = File.createTempFile("edit_all_rotations_src", ".pdf").apply { deleteOnExit() }
        val document = Document(PageSize.LETTER)
        PdfWriter.getInstance(document, FileOutputStream(source))
        document.open()
        for (page in 1..4) {
            if (page > 1) document.newPage()
            document.add(Paragraph("Base page $page"))
        }
        document.close()

        val rotatedFile = File.createTempFile("edit_all_rotations", ".pdf").apply { deleteOnExit() }
        val setupReader = PdfReader(source.readBytes())
        val setupStamper = PdfStamper(setupReader, FileOutputStream(rotatedFile))
        try {
            setupReader.getPageN(1).put(PdfName.ROTATE, PdfNumber(0))
            setupReader.getPageN(2).put(PdfName.ROTATE, PdfNumber(90))
            setupReader.getPageN(3).put(PdfName.ROTATE, PdfNumber(180))
            setupReader.getPageN(4).put(PdfName.ROTATE, PdfNumber(270))
        } finally {
            setupStamper.close()
            setupReader.close()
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

        val reader = PdfReader(output.toByteArray())
        try {
            assertEquals(4, reader.numberOfPages)
            assertTrue(PdfTextExtractor.getTextFromPage(reader, 1).contains("Rot0 Note"))
            assertTrue(PdfTextExtractor.getTextFromPage(reader, 2).contains("Rot90 Note"))
            assertTrue(PdfTextExtractor.getTextFromPage(reader, 3).contains("Rot180 Note"))
            assertTrue(PdfTextExtractor.getTextFromPage(reader, 4).contains("Rot270 Note"))

            val p2Stream = String(reader.getPageContent(2), Charsets.ISO_8859_1)
            val p3Stream = String(reader.getPageContent(3), Charsets.ISO_8859_1)
            val p4Stream = String(reader.getPageContent(4), Charsets.ISO_8859_1)
            assertTrue("90-deg page must emit 90-deg text matrix", p2Stream.contains("0 1 -1 0 "))
            assertTrue("180-deg page must emit 180-deg text matrix", p3Stream.contains("-1 0 0 -1 "))
            assertTrue("270-deg page must emit 270-deg text matrix", p4Stream.contains("0 -1 1 0 "))
        } finally {
            reader.close()
        }
    }

    @Test
    fun multilineTextAnnotationRendersDistinctLinesOnRotatedAndUprightPages() {
        val context = RuntimeEnvironment.getApplication()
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

        val reader = PdfReader(output.toByteArray())
        try {
            val page1Text = PdfTextExtractor.getTextFromPage(reader, 1)
            val page2Text = PdfTextExtractor.getTextFromPage(reader, 2)
            assertTrue(page1Text.contains("Line One"))
            assertTrue(page1Text.contains("Line Two"))
            assertTrue(page2Text.contains("Rot Line A"))
            assertTrue(page2Text.contains("Rot Line B"))

            val p2Stream = String(reader.getPageContent(2), Charsets.ISO_8859_1)
            val tmMatches = Regex("0 1 -1 0 [0-9.]+ [0-9.]+ Tm").findAll(p2Stream).count()
            assertEquals("Expected two separate line text matrices on rotated page 2", 2, tmMatches)
        } finally {
            reader.close()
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
        val source = File.createTempFile("edit_annotations_source", ".pdf")
        source.deleteOnExit()
        val document = Document(PageSize.LETTER)
        val writer = PdfWriter.getInstance(document, FileOutputStream(source))
        document.open()
        for (page in 1..3) {
            if (page > 1) document.newPage()
            document.add(Paragraph("Original page $page"))
            drawReferenceGrid(writer)
        }
        document.close()

        val rotated = File.createTempFile("edit_annotations_rotated", ".pdf")
        rotated.deleteOnExit()
        val reader = PdfReader(source.readBytes())
        val stamper = PdfStamper(reader, FileOutputStream(rotated))
        try {
            reader.getPageN(2).put(PdfName.ROTATE, PdfNumber(90))
        } finally {
            stamper.close()
            reader.close()
        }
        return rotated
    }

    private fun drawReferenceGrid(writer: PdfWriter) {
        val canvas = writer.directContent
        canvas.saveState()
        canvas.setColorStroke(BaseColor(190, 190, 190))
        canvas.setLineWidth(0.35f)
        for (division in 1 until 10) {
            val x = 612f * division / 10f
            val y = 792f * division / 10f
            canvas.moveTo(x, 0f)
            canvas.lineTo(x, 792f)
            canvas.moveTo(0f, y)
            canvas.lineTo(612f, y)
        }
        canvas.stroke()
        canvas.setColorStroke(BaseColor(90, 90, 90))
        canvas.setLineWidth(0.8f)
        canvas.moveTo(306f, 378f)
        canvas.lineTo(306f, 414f)
        canvas.moveTo(288f, 396f)
        canvas.lineTo(324f, 396f)
        canvas.stroke()
        canvas.restoreState()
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
                pageIndex = 2, // rotated 90 degrees clockwise
                xRatio = 0.25f,
                yRatio = 0.30f,
                widthRatio = 0.34f,
                heightRatio = 0.14f,
                outputStream = output
            )
        } finally {
            signature.recycle()
        }

        val signedReader = PdfReader(output.toByteArray())
        try {
            assertEquals(3, signedReader.numberOfPages)
            assertEquals(90, signedReader.getPageRotation(2))
            assertEquals(792f, signedReader.getPageSizeWithRotation(2).width, 0.01f)
            assertEquals(612f, signedReader.getPageSizeWithRotation(2).height, 0.01f)
            val content = String(signedReader.getPageContent(2), Charsets.ISO_8859_1)
            assertTrue("Rotated signPdf must stamp image XObject onto page 2", content.contains(" Do"))
            assertTrue("Rotated signPdf must emit an affine cm transform", content.contains(" cm"))
        } finally {
            signedReader.close()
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
        val textReader = PdfReader(textPdfOut.toByteArray())
        try {
            val extracted = PdfTextExtractor.getTextFromPage(textReader, 1)
            assertTrue("Expected accented text, got: $extracted", extracted.contains("Résumé"))
            assertTrue("Expected Euro sign, got: $extracted", extracted.contains("€45"))
            assertTrue("Expected em-dash and Cyrillic, got: $extracted", extracted.contains("Д"))
        } finally {
            textReader.close()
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
        val watermarkReader = PdfReader(watermarkOut.toByteArray())
        try {
            val wmText = PdfTextExtractor.getTextFromPage(watermarkReader, 1)
            assertTrue("Expected accented watermark, got: $wmText", wmText.contains("CONFIDÉNTIAL"))
            assertTrue("Expected Euro watermark symbol, got: $wmText", wmText.contains("€2026"))
        } finally {
            watermarkReader.close()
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
        val annotatedReader = PdfReader(annotatedOut.toByteArray())
        try {
            val noteText = PdfTextExtractor.getTextFromPage(annotatedReader, 1)
            assertTrue("Expected Café note, got: $noteText", noteText.contains("Café"))
            assertTrue("Expected Rupee symbol, got: $noteText", noteText.contains("₹500"))
            assertTrue("Expected Euro symbol, got: $noteText", noteText.contains("€10"))
        } finally {
            annotatedReader.close()
        }
    }
}
