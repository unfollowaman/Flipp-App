package com.example

import android.net.Uri
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.pdfengine.PdfPasswordException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfUtilsUnlockTest {

    private fun createDummyPdf(pages: List<String> = listOf("Page 1: Unlocked document content", "Page 2: Second page data")): File {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val file = File.createTempFile("dummy_unlock", ".pdf")
        file.deleteOnExit()
        PDDocument().use { document ->
            for (text in pages) {
                val page = PDPage(PDRectangle.A4)
                document.addPage(page)
                PDPageContentStream(document, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText(text)
                    cs.endText()
                }
            }
            document.save(file)
        }
        return file
    }

    private fun createProtectedPdf(password: String, pages: List<String>): File {
        val plainFile = createDummyPdf(pages)
        val protectedFile = File.createTempFile("protected_source", ".pdf")
        protectedFile.deleteOnExit()
        val context = RuntimeEnvironment.getApplication()
        FileOutputStream(protectedFile).use { fos ->
            PdfUtils.protectPdf(context, Uri.fromFile(plainFile), password, fos)
        }
        return protectedFile
    }

    @Test
    fun test4_unlockPasswordProtectedPdf_producesDecryptedPdfWithExpectedPages() {
        val context = RuntimeEnvironment.getApplication()
        val password = "MySecretUnlockPassword!"
        val pages = listOf("Page 1: Unlocked document content", "Page 2: Second page data")
        val protectedFile = createProtectedPdf(password, pages)
        val protectedUri = Uri.fromFile(protectedFile)

        val unlockedFile = File.createTempFile("unlocked_result", ".pdf")
        unlockedFile.deleteOnExit()

        FileOutputStream(unlockedFile).use { fos ->
            PdfUtils.unlockPdf(context, protectedUri, password, fos)
        }

        assertTrue("Unlocked file must exist and have non-zero size", unlockedFile.length() > 0)

        PDDocument.load(unlockedFile).use { doc ->
            assertNotNull(doc)
            assertFalse("Unlocked PDF must have isEncrypted = false", doc.isEncrypted)
            assertEquals("Page count must be preserved", 2, doc.numberOfPages)

            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            assertTrue("Page 1 text preserved", stripper.getText(doc).contains("Page 1: Unlocked document content"))
            stripper.startPage = 2; stripper.endPage = 2
            assertTrue("Page 2 text preserved", stripper.getText(doc).contains("Page 2: Second page data"))
        }
    }

    @Test
    fun test_unlockPdf_withWrongPassword_throwsPasswordException() {
        val context = RuntimeEnvironment.getApplication()
        val correctPassword = "CorrectPassword123"
        val protectedFile = createProtectedPdf(correctPassword, listOf("Secret page"))
        val protectedUri = Uri.fromFile(protectedFile)

        val unlockedFile = File.createTempFile("failed_unlock", ".pdf")
        unlockedFile.deleteOnExit()

        assertThrows(PdfPasswordException::class.java) {
            FileOutputStream(unlockedFile).use { fos ->
                PdfUtils.unlockPdf(context, protectedUri, "WrongPassword456", fos)
            }
        }
    }

    @Test
    fun test_unlockPdf_corruptedFile_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val corruptFile = File.createTempFile("corrupt_unlock", ".pdf")
        corruptFile.deleteOnExit()
        corruptFile.writeBytes("INVALID_PDF_DATA_STREAM".toByteArray())
        val corruptUri = Uri.fromFile(corruptFile)

        val outputFile = File.createTempFile("out_corrupt_unlock", ".pdf")
        outputFile.deleteOnExit()

        assertThrows(Exception::class.java) {
            FileOutputStream(outputFile).use { fos ->
                PdfUtils.unlockPdf(context, corruptUri, "anyPassword", fos)
            }
        }
    }

    @Test
    fun test_unlockPdf_unencryptedPdf_handlesGracefully() {
        val context = RuntimeEnvironment.getApplication()
        val plainFile = createDummyPdf(listOf("Plain text page"))
        val plainUri = Uri.fromFile(plainFile)

        val outputFile = File.createTempFile("out_plain_unlock", ".pdf")
        outputFile.deleteOnExit()

        FileOutputStream(outputFile).use { fos ->
            PdfUtils.unlockPdf(context, plainUri, "irrelevantPassword", fos)
        }

        assertTrue(outputFile.length() > 0)
        PDDocument.load(outputFile).use { doc ->
            assertFalse(doc.isEncrypted)
            assertEquals(1, doc.numberOfPages)
        }
    }

    @Test
    fun test_unlockPdf_nonExistentUri_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val nonExistentUri = Uri.parse("file:///nonexistent/file.pdf")
        val outputFile = File.createTempFile("dummy_unlock_out", ".pdf")
        outputFile.deleteOnExit()

        assertThrows(Exception::class.java) {
            FileOutputStream(outputFile).use { fos ->
                PdfUtils.unlockPdf(context, nonExistentUri, "pass", fos)
            }
        }
    }
}
