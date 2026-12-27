package com.example

import android.content.Context
import android.net.Uri
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertThrows
import org.junit.Assert.assertEquals
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsSplitTest {

    private fun createDummyPdf(context: Context): File {
        PDFBoxResourceLoader.init(context)
        val file = File.createTempFile("dummy", ".pdf")
        file.deleteOnExit()
        PDDocument().use { doc ->
            listOf("Page 1", "Page 2", "Page 3").forEach { label ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(label)
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun testSplitPdf_invalidRange_startPageLessThanOne() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createDummyPdf(context)
        val uri = Uri.fromFile(pdfFile)

        val outputStream = ByteArrayOutputStream()

        val exception = assertThrows(IllegalArgumentException::class.java) {
            PdfUtils.splitPdf(context, uri, 0, 2, outputStream)
        }
        assertEquals("No valid pages in range.", exception.message)
    }

    @Test
    fun testSplitPdf_invalidRange_endPageGreaterThanTotal() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createDummyPdf(context)
        val uri = Uri.fromFile(pdfFile)

        val outputStream = ByteArrayOutputStream()

        val exception = assertThrows(IllegalArgumentException::class.java) {
            PdfUtils.splitPdf(context, uri, 1, 4, outputStream)
        }
        assertEquals("No valid pages in range.", exception.message)
    }

    @Test
    fun testSplitPdf_invalidRange_startPageGreaterThanEndPage() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createDummyPdf(context)
        val uri = Uri.fromFile(pdfFile)

        val outputStream = ByteArrayOutputStream()

        val exception = assertThrows(IllegalArgumentException::class.java) {
            PdfUtils.splitPdf(context, uri, 3, 2, outputStream)
        }
        assertEquals("No valid pages in range.", exception.message)
    }

    @Test
    fun testSplitPdf_validRange_doesNotThrow() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createDummyPdf(context)
        val uri = Uri.fromFile(pdfFile)

        val outputStream = ByteArrayOutputStream()

        // This should not throw an exception
        PdfUtils.splitPdf(context, uri, 1, 2, outputStream)
    }

    @Test
    fun testSplitPdf_nonExistentUri_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val nonExistentUri = Uri.parse("file:///nonexistent/dummy.pdf")
        val outputStream = ByteArrayOutputStream()

        assertThrows(Exception::class.java) {
            PdfUtils.splitPdf(context, nonExistentUri, 1, 2, outputStream)
        }
    }
}
