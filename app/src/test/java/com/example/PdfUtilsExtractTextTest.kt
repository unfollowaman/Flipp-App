package com.example

import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsExtractTextTest {

    private fun createPdfWithText(pages: List<String>): File {
        PDFBoxResourceLoader.init(RuntimeEnvironment.getApplication())
        val file = File.createTempFile("extract_test", ".pdf")
        file.deleteOnExit()
        PDDocument().use { doc ->
            for (pageText in pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(pageText.ifEmpty { " " })
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun testExtractTextFromPdf_singlePageText() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithText(listOf("Hello World PDF"))
        val uri = Uri.fromFile(pdfFile)

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val result = PdfUtils.extractTextFromPdf(context, uri) { current, total ->
            progressUpdates.add(current to total)
        }

        assertEquals("Hello World PDF", result)
        assertEquals(1, progressUpdates.size)
        assertEquals(1 to 1, progressUpdates[0])
    }

    @Test
    fun testExtractTextFromPdf_multiPageText() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithText(listOf("First Page Content", "Second Page Content"))
        val uri = Uri.fromFile(pdfFile)

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val result = PdfUtils.extractTextFromPdf(context, uri) { current, total ->
            progressUpdates.add(current to total)
        }

        assertTrue(result.contains("First Page Content"))
        assertTrue(result.contains("Second Page Content"))
        assertEquals(2, progressUpdates.size)
        assertEquals(1 to 2, progressUpdates[0])
        assertEquals(2 to 2, progressUpdates[1])
    }

    @Test
    fun testExtractTextFromPdf_blankPdf() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithText(listOf(""))
        val uri = Uri.fromFile(pdfFile)

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val result = PdfUtils.extractTextFromPdf(context, uri) { current, total ->
            progressUpdates.add(current to total)
        }

        assertEquals("", result)
        assertEquals(1, progressUpdates.size)
        assertEquals(1 to 1, progressUpdates[0])
    }

    @Test
    fun testExtractTextFromPdf_invalidUri_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val invalidUri = Uri.parse("content://invalid/nonexistent.pdf")

        val exception = assertThrows(Exception::class.java) {
            PdfUtils.extractTextFromPdf(context, invalidUri) { _, _ -> }
        }

        val msg = exception.message ?: ""
        assertTrue(msg.contains("Failed to open input stream") || msg.contains("ShadowContentResolver"))
    }
}
