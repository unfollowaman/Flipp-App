package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfBoxDocumentEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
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
        PdfBoxDocumentEngine.ensureInitialized(context)
        val sourceFile = File(context.cacheDir, "wm_source.pdf")
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("Base page content")
                    cs.endText()
                }
                doc.save(sourceFile)
            }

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

            PDDocument.load(diagonalOut.toByteArray()).use { diagDoc ->
                val diagText = PDFTextStripper().getText(diagDoc)
                val compact = diagText.replace(Regex("\\s+"), "")
                assertTrue(
                    "Diagonal PDF should contain CONFIDENTIAL, got: $diagText",
                    diagText.contains("CONFIDENTIAL") || compact.contains("CONFIDENTIAL")
                )
            }

            PDDocument.load(tiledOut.toByteArray()).use { tiledDoc ->
                val tiledText = PDFTextStripper().getText(tiledDoc)
                val directOccurrences = "DRAFT".toRegex().findAll(tiledText).count()
                val collapsedOccurrences = "DRAFT".toRegex().findAll(tiledText.replace(Regex("\\s+"), "")).count()
                val maxFound = maxOf(directOccurrences, collapsedOccurrences)
                assertTrue("Tiled watermark should stamp multiple tiles, found $maxFound", maxFound >= 4)
            }
        } finally {
            sourceFile.delete()
        }
    }
}
