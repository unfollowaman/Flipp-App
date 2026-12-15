package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.itextpdf.text.Document
import com.itextpdf.text.Paragraph
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfWriter
import com.itextpdf.text.pdf.parser.PdfTextExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProtectPdfValidationTest {

    @Test
    fun blankConfirmPasswordDoesNotBypassValidation() {
        val error = validateProtectPasswords(password = "Secret123!", confirmPassword = "")
        assertNotNull("Blank confirmation must be rejected", error)
    }

    @Test
    fun blankPasswordIsRejected() {
        val error = validateProtectPasswords(password = "   ", confirmPassword = "   ")
        assertNotNull("Blank password must be rejected", error)
    }

    @Test
    fun mismatchedPasswordsAreRejected() {
        val error = validateProtectPasswords(password = "Secret123!", confirmPassword = "Secret124!")
        assertEquals("Passwords do not match.", error)
    }

    @Test
    fun matchingPasswordsPassValidation() {
        val error = validateProtectPasswords(password = "Secret123!", confirmPassword = "Secret123!")
        assertNull(error)
    }

    @Test
    fun passwordStrengthScalesProperly() {
        assertEquals(PasswordStrengthLevel.EMPTY, evaluatePasswordStrength(""))
        assertEquals(PasswordStrengthLevel.WEAK, evaluatePasswordStrength("abc"))
        assertEquals(PasswordStrengthLevel.FAIR, evaluatePasswordStrength("secret1"))
        assertEquals(PasswordStrengthLevel.STRONG, evaluatePasswordStrength("Flipp-Secret-2026!"))
    }

    @Test
    fun addWatermarkToPdfSupportsDiagonalAndTiledModes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceFile = File(context.cacheDir, "wm_source.pdf")
        try {
            val doc = Document()
            PdfWriter.getInstance(doc, FileOutputStream(sourceFile))
            doc.open()
            doc.add(Paragraph("Base page content"))
            doc.close()

            val uri = Uri.fromFile(sourceFile)
            val diagonalOut = ByteArrayOutputStream()
            PdfUtils.addWatermarkToPdf(
                context = context,
                pdfUri = uri,
                watermarkText = "CONFIDENTIAL",
                opacity = 0.35f,
                rotation = 45f,
                fontSize = 48f,
                outputStream = diagonalOut,
                tiled = false
            )
            val tiledOut = ByteArrayOutputStream()
            PdfUtils.addWatermarkToPdf(
                context = context,
                pdfUri = uri,
                watermarkText = "DRAFT",
                opacity = 0.35f,
                rotation = 35f,
                fontSize = 48f,
                outputStream = tiledOut,
                tiled = true
            )

            val diagReader = PdfReader(diagonalOut.toByteArray())
            val diagText = PdfTextExtractor.getTextFromPage(diagReader, 1)
            diagReader.close()
            assertTrue("Diagonal PDF should contain CONFIDENTIAL", diagText.contains("CONFIDENTIAL"))

            val tiledReader = PdfReader(tiledOut.toByteArray())
            val tiledText = PdfTextExtractor.getTextFromPage(tiledReader, 1)
            tiledReader.close()
            val draftOccurrences = "DRAFT".toRegex().findAll(tiledText).count()
            assertTrue("Tiled watermark should stamp multiple tiles, found $draftOccurrences", draftOccurrences >= 4)
        } finally {
            sourceFile.delete()
        }
    }
}
