package com.example

import android.net.Uri
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.pdfengine.PdfPasswordException
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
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
class PdfUtilsProtectTest {

    private fun createDummyPdf(pages: List<String> = listOf("Page 1: Confidential content", "Page 2: Sensitive financial data")): File {
        val context = RuntimeEnvironment.getApplication()
        PdfBoxDocumentEngine.ensureInitialized(context)
        val file = File.createTempFile("dummy_protect", ".pdf")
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

    private fun createCorruptedFile(): File {
        val file = File.createTempFile("corrupt_test", ".pdf")
        file.deleteOnExit()
        file.writeBytes("This is not a valid PDF file content at all. Corrupted payload header.".toByteArray())
        return file
    }

    @Test
    fun test1_protectOrdinaryPdfWithPassword_createsEncryptedPdfWithExpectedPages() {
        val context = RuntimeEnvironment.getApplication()
        val pageTexts = listOf("Page 1: Confidential content", "Page 2: Sensitive financial data")
        val inputFile = createDummyPdf(pageTexts)
        val inputUri = Uri.fromFile(inputFile)

        val outputFile = File.createTempFile("protected_output", ".pdf")
        outputFile.deleteOnExit()

        val password = "secret_password_123"

        FileOutputStream(outputFile).use { fos ->
            PdfUtils.protectPdf(
                context = context,
                pdfUri = inputUri,
                password = password,
                outputStream = fos
            )
        }

        assertTrue("Protected file must exist and have non-zero size", outputFile.length() > 0)

        assertThrows(InvalidPasswordException::class.java) {
            PDDocument.load(outputFile).close()
        }

        PDDocument.load(outputFile, password).use { doc ->
            assertNotNull(doc)
            assertTrue("PDF must report isEncrypted = true", doc.isEncrypted)
            assertEquals("Page count must match original", 2, doc.numberOfPages)

            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            assertTrue("Page 1 text must match original", stripper.getText(doc).contains("Page 1: Confidential content"))
            stripper.startPage = 2; stripper.endPage = 2
            assertTrue("Page 2 text must match original", stripper.getText(doc).contains("Page 2: Sensitive financial data"))
        }
    }

    @Test
    fun test2_openProtectedPdfWithCorrectPassword() {
        val context = RuntimeEnvironment.getApplication()
        val inputFile = createDummyPdf()
        val outputFile = File.createTempFile("protected_test2", ".pdf")
        outputFile.deleteOnExit()
        val password = "CorrectPassword_456!"

        FileOutputStream(outputFile).use { fos ->
            PdfUtils.protectPdf(context, Uri.fromFile(inputFile), password, fos)
        }

        PDDocument.load(outputFile, password).use { doc ->
            assertTrue(doc.isEncrypted)
            assertEquals(2, doc.numberOfPages)
        }
    }

    @Test
    fun test3_rejectIncorrectPasswordGracefully() {
        val context = RuntimeEnvironment.getApplication()
        val inputFile = createDummyPdf()
        val outputFile = File.createTempFile("protected_test3", ".pdf")
        outputFile.deleteOnExit()
        val password = "ActualPassword789"

        FileOutputStream(outputFile).use { fos ->
            PdfUtils.protectPdf(context, Uri.fromFile(inputFile), password, fos)
        }

        assertThrows(InvalidPasswordException::class.java) {
            PDDocument.load(outputFile).close()
        }

        assertThrows(InvalidPasswordException::class.java) {
            PDDocument.load(outputFile, "WrongPassword").close()
        }
    }

    @Test
    fun test5_handleInvalidOrCorruptedPdf() {
        val context = RuntimeEnvironment.getApplication()
        val corruptFile = createCorruptedFile()
        val corruptUri = Uri.fromFile(corruptFile)
        val outputFile = File.createTempFile("out_corrupt", ".pdf")
        outputFile.deleteOnExit()

        assertThrows(Exception::class.java) {
            FileOutputStream(outputFile).use { fos ->
                PdfUtils.protectPdf(context, corruptUri, "anyPass", fos)
            }
        }
    }

    @Test
    fun test6_handleAlreadyEncryptedPdf() {
        val context = RuntimeEnvironment.getApplication()
        val inputFile = createDummyPdf()
        val protectedFile = File.createTempFile("already_encrypted", ".pdf")
        protectedFile.deleteOnExit()
        val firstPassword = "initial_password_1"

        FileOutputStream(protectedFile).use { fos ->
            PdfUtils.protectPdf(context, Uri.fromFile(inputFile), firstPassword, fos)
        }

        val outputSecondFile = File.createTempFile("second_protected", ".pdf")
        outputSecondFile.deleteOnExit()

        assertThrows(PdfPasswordException::class.java) {
            FileOutputStream(outputSecondFile).use { fos ->
                PdfUtils.protectPdf(context, Uri.fromFile(protectedFile), "second_password_2", fos)
            }
        }
    }

    @Test
    fun test7_handleUnsupportedOrMalformedEncryptionGracefully() {
        val context = RuntimeEnvironment.getApplication()
        val corruptFile = createCorruptedFile()
        val corruptUri = Uri.fromFile(corruptFile)

        val isEncrypted = PdfUtils.isPdfEncrypted(context, corruptUri)
        assertFalse("Corrupted file is not a valid encrypted PDF", isEncrypted)
    }

    @Test
    fun testProtectPdf_emptyPassword_throwsIllegalArgumentException() {
        val context = RuntimeEnvironment.getApplication()
        val inputFile = createDummyPdf()
        val outputFile = File.createTempFile("out_empty_pass", ".pdf")
        outputFile.deleteOnExit()

        assertThrows(IllegalArgumentException::class.java) {
            FileOutputStream(outputFile).use { fos ->
                PdfUtils.protectPdf(context, Uri.fromFile(inputFile), "", fos)
            }
        }
    }

    @Test
    fun testProtectPdf_nonExistentUri_throwsException() {
        val context = RuntimeEnvironment.getApplication()
        val nonExistentUri = Uri.parse("file:///nonexistent/file.pdf")
        val outputFile = File.createTempFile("dummy_out", ".pdf")
        outputFile.deleteOnExit()

        assertThrows(Exception::class.java) {
            FileOutputStream(outputFile).use { fos ->
                PdfUtils.protectPdf(
                    context = context,
                    pdfUri = nonExistentUri,
                    password = "pass",
                    outputStream = fos
                )
            }
        }
    }

    @Test
    fun testIsPdfEncrypted_detectsEncryptedAndUnencryptedPdfsCorrectly() {
        val context = RuntimeEnvironment.getApplication()
        val plainFile = createDummyPdf()
        val plainUri = Uri.fromFile(plainFile)

        assertFalse("Plain PDF should not be reported as encrypted", PdfUtils.isPdfEncrypted(context, plainUri))

        val protectedFile = File.createTempFile("check_encrypted", ".pdf")
        protectedFile.deleteOnExit()
        FileOutputStream(protectedFile).use { fos ->
            PdfUtils.protectPdf(context, plainUri, "CheckPass123", fos)
        }

        assertTrue("Protected PDF must be reported as encrypted", PdfUtils.isPdfEncrypted(context, Uri.fromFile(protectedFile)))
    }
}
