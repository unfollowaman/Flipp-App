package com.example

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsTextToPdfTest {

    @Test
    fun testTextToPdf_basicA4TextConversion() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = "Hello World text to PDF"
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "A4",
            fontSize = 12f,
            margin = 36f,
            alignment = "left",
            outputStream = outputStream
        )

        val pdfBytes = outputStream.toByteArray()
        assertTrue(pdfBytes.isNotEmpty())

        PDDocument.load(pdfBytes).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val extractedText = PDFTextStripper().getText(doc)
            assertEquals(text, extractedText.trim())

            val pageSize = doc.getPage(0).mediaBox
            assertEquals(PDRectangle.A4.width, pageSize.width, 0.1f)
            assertEquals(PDRectangle.A4.height, pageSize.height, 0.1f)
        }
    }

    @Test
    fun testTextToPdf_letterPageSize() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = "Letter Size PDF Document"
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "LETTER",
            fontSize = 14f,
            margin = 18f,
            alignment = "center",
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val pageSize = doc.getPage(0).mediaBox
            assertEquals(PDRectangle.LETTER.width, pageSize.width, 0.1f)
            assertEquals(PDRectangle.LETTER.height, pageSize.height, 0.1f)

            val extractedText = PDFTextStripper().getText(doc)
            assertEquals(text, extractedText.trim())
        }
    }

    @Test
    fun testTextToPdf_unknownPageSizeDefaultsToA4() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = "Unknown Page Size Test"
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "CUSTOM_UNKNOWN",
            fontSize = 10f,
            margin = 36f,
            alignment = "right",
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            val pageSize = doc.getPage(0).mediaBox
            assertEquals(PDRectangle.A4.width, pageSize.width, 0.1f)
            assertEquals(PDRectangle.A4.height, pageSize.height, 0.1f)
        }
    }

    @Test
    fun testTextToPdf_caseInsensitivePageSizeAndAlignment() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = "Case Insensitivity Test"
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "letter",
            fontSize = 12f,
            margin = 20f,
            alignment = "CENTER",
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            val pageSize = doc.getPage(0).mediaBox
            assertEquals(PDRectangle.LETTER.width, pageSize.width, 0.1f)

            val extractedText = PDFTextStripper().getText(doc)
            assertEquals(text, extractedText.trim())
        }
    }

    @Test
    fun testTextToPdf_alignments() {
        val alignments = listOf("left", "center", "right", "justified", "invalid_alignment")
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)

        for (align in alignments) {
            val outputStream = ByteArrayOutputStream()
            PdfUtils.textToPdf(
                context = context,
                text = "Text with alignment: $align",
                pageSizeOption = "A4",
                fontSize = 12f,
                margin = 36f,
                alignment = align,
                outputStream = outputStream
            )

            PDDocument.load(outputStream.toByteArray()).use { doc ->
                assertEquals(1, doc.numberOfPages)
                val extracted = PDFTextStripper().getText(doc)
                assertTrue(extracted.contains(align))
            }
        }
    }

    @Test
    fun testTextToPdf_multiLineText() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = "First Line\nSecond Line\nThird Line"
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "A4",
            fontSize = 12f,
            margin = 36f,
            alignment = "left",
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            val extractedText = PDFTextStripper().getText(doc)
            assertTrue(extractedText.contains("First Line"))
            assertTrue(extractedText.contains("Second Line"))
            assertTrue(extractedText.contains("Third Line"))
        }
    }

    @Test
    fun testTextToPdf_emptyStringText() {
        val context = RuntimeEnvironment.getApplication()
        PDFBoxResourceLoader.init(context)
        val text = ""
        val outputStream = ByteArrayOutputStream()

        PdfUtils.textToPdf(
            context = context,
            text = text,
            pageSizeOption = "A4",
            fontSize = 12f,
            margin = 36f,
            alignment = "left",
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            assertEquals(1, doc.numberOfPages)
        }
    }
}
