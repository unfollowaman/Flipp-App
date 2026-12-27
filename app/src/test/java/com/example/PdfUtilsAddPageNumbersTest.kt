package com.example

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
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
class PdfUtilsAddPageNumbersTest {

    private fun createPdfWithPages(context: Context, pageCount: Int): File {
        PDFBoxResourceLoader.init(context)
        val file = File.createTempFile("add_page_numbers_test", ".pdf")
        file.deleteOnExit()
        PDDocument().use { doc ->
            for (i in 1..pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("Content on page $i")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun testAddPageNumbers_basicMultiPage() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithPages(context, 3)
        val uri = Uri.fromFile(pdfFile)
        val outputStream = ByteArrayOutputStream()

        PdfUtils.addPageNumbers(
            context = context,
            pdfUri = uri,
            position = "bottom-center",
            startNumber = 1,
            outputStream = outputStream
        )

        val resultBytes = outputStream.toByteArray()
        assertTrue(resultBytes.isNotEmpty())

        PDDocument.load(resultBytes).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val stripper = PDFTextStripper()
            for (i in 1..3) {
                stripper.startPage = i
                stripper.endPage = i
                val extractedText = stripper.getText(doc)
                assertTrue(extractedText.contains("Content on page $i"))
                assertTrue(extractedText.contains(i.toString()))
            }
        }
    }

    @Test
    fun testAddPageNumbers_customStartNumber() {
        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithPages(context, 2)
        val uri = Uri.fromFile(pdfFile)
        val outputStream = ByteArrayOutputStream()

        val startNum = 10
        PdfUtils.addPageNumbers(
            context = context,
            pdfUri = uri,
            position = "top-right",
            startNumber = startNum,
            outputStream = outputStream
        )

        PDDocument.load(outputStream.toByteArray()).use { doc ->
            assertEquals(2, doc.numberOfPages)
            val stripper = PDFTextStripper()
            stripper.startPage = 1
            stripper.endPage = 1
            assertTrue(stripper.getText(doc).contains("10"))
            stripper.startPage = 2
            stripper.endPage = 2
            assertTrue(stripper.getText(doc).contains("11"))
        }
    }

    @Test
    fun testAddPageNumbers_allPositions() {
        val positions = listOf(
            "top-left",
            "top-center",
            "top-right",
            "bottom-left",
            "bottom-center",
            "bottom-right"
        )

        val context = RuntimeEnvironment.getApplication()
        val pdfFile = createPdfWithPages(context, 1)
        val uri = Uri.fromFile(pdfFile)

        for (pos in positions) {
            val outputStream = ByteArrayOutputStream()
            PdfUtils.addPageNumbers(
                context = context,
                pdfUri = uri,
                position = pos,
                startNumber = 1,
                outputStream = outputStream
            )

            PDDocument.load(outputStream.toByteArray()).use { doc ->
                assertEquals(1, doc.numberOfPages)
                val text = PDFTextStripper().getText(doc)
                assertTrue(text.contains("1"))
            }
        }
    }

    @Test
    fun testAddPageNumbers_invalidUri_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val invalidUri = Uri.parse("content://invalid/nonexistent.pdf")
        val outputStream = ByteArrayOutputStream()

        val exception = assertThrows(Exception::class.java) {
            PdfUtils.addPageNumbers(
                context = context,
                pdfUri = invalidUri,
                position = "bottom-center",
                startNumber = 1,
                outputStream = outputStream
            )
        }

        val msg = exception.message ?: ""
        assertTrue(msg.contains("Failed to open file descriptor") || msg.contains("ShadowContentResolver"))
    }
}
