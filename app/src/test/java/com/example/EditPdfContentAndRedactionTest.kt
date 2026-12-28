package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.cos.COSStream
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDMetadata
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w405dp-h720dp-xxhdpi",
    shadows = [
        ProgressBehaviorTest.ShadowPdfRendererImpl::class,
        ProgressBehaviorTest.ShadowPdfRendererPageImpl::class
    ]
)
class EditPdfContentAndRedactionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxDocumentEngine.ensureInitialized(context)
        workDir = File(context.cacheDir, "edit_redact_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
    }

    @Test
    fun inspectsReplacesDeletesAndInsertsNativePdfTextIncludingRotatedPagesAndPreservesUnaffectedContent() {
        val pdfFile = File(workDir, "contract_editable.pdf")
        PDDocument().use { doc ->
            // Page 1: Upright
            val p1 = PDPage(PDRectangle.LETTER) // 612 x 792
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(60f, 710f)
                cs.showText("Confidential Draft 2025")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(60f, 660f)
                cs.showText("Remove This Clause Now")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(60f, 600f)
                cs.showText("Keep Clause Three Intact")
                cs.endText()
            }

            // Page 2: Rotated 90 degrees
            val p2 = PDPage(PDRectangle.LETTER).apply { rotation = 90 }
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.setTextMatrix(Matrix(0f, 1f, -1f, 0f, 100f, 120f))
                cs.showText("Rotated Original Heading")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val uri = Uri.fromFile(pdfFile)
        val p1Inspect = PdfUtils.inspectPageTextBlocks(context, uri, pageNumber = 1)
        assertFalse(p1Inspect.isLikelyScannedOrVectorOnly)
        val draftBlock = p1Inspect.textBlocks.firstOrNull { it.text.contains("Confidential Draft 2025") }
        val deleteBlock = p1Inspect.textBlocks.firstOrNull { it.text.contains("Remove This Clause Now") }
        assertTrue("Expected Draft block detected cleanly", draftBlock != null && draftBlock.isBold)
        assertTrue("Expected Delete block detected cleanly", deleteBlock != null)

        val p2Inspect = PdfUtils.inspectPageTextBlocks(context, uri, pageNumber = 2)
        val rotBlock = p2Inspect.textBlocks.firstOrNull { it.text.contains("Rotated Original Heading") }
        assertTrue("Expected rotated page block detected cleanly", rotBlock != null)

        val ops = listOf(
            PdfContentOperation.ReplaceText(
                pageNumber = 1,
                blockId = draftBlock!!.id,
                originalBounds = draftBlock.bounds,
                baselineNormY = draftBlock.baselineNormY,
                originalText = draftBlock.text,
                newText = "Approved Public 2026",
                fontSizePt = draftBlock.fontSizePt,
                isBold = draftBlock.isBold,
                isItalic = draftBlock.isItalic,
                colorArgb = draftBlock.colorArgb
            ),
            PdfContentOperation.DeleteText(
                pageNumber = 1,
                blockId = deleteBlock!!.id,
                originalBounds = deleteBlock.bounds,
                originalText = deleteBlock.text
            ),
            PdfContentOperation.InsertText(
                pageNumber = 1,
                position = PagePoint(0.10f, 0.45f),
                text = "Inserted Native Clause",
                fontSizePt = 13f,
                isBold = true,
                isItalic = false,
                colorArgb = Color.BLACK
            ),
            PdfContentOperation.ReplaceText(
                pageNumber = 2,
                blockId = rotBlock!!.id,
                originalBounds = rotBlock.bounds,
                baselineNormY = rotBlock.baselineNormY,
                originalText = rotBlock.text,
                newText = "Rotated Updated Heading",
                fontSizePt = rotBlock.fontSizePt,
                isBold = rotBlock.isBold,
                isItalic = rotBlock.isItalic,
                colorArgb = rotBlock.colorArgb
            )
        )

        val outBytes = ByteArrayOutputStream()
        val result = PdfUtils.exportEditedPdf(
            context = context,
            pdfUri = uri,
            contentOperations = ops,
            redactions = emptyList(),
            annotationsByPage = emptyMap(),
            outputStream = outBytes
        )
        assertEquals(2, result.pagesModified)
        assertEquals(2, result.textBlocksReplaced)
        assertEquals(1, result.textBlocksDeleted)
        assertEquals(1, result.textBlocksInserted)

        PDDocument.load(outBytes.toByteArray()).use { editedDoc ->
            val stripper = PDFTextStripper()
            stripper.startPage = 1; stripper.endPage = 1
            val p1Text = stripper.getText(editedDoc)
            assertTrue("Expected replacement text, got: $p1Text", p1Text.contains("Approved Public 2026"))
            assertTrue("Expected inserted text, got: $p1Text", p1Text.contains("Inserted Native Clause"))
            assertTrue("Expected unaffected text, got: $p1Text", p1Text.contains("Keep Clause Three Intact"))
            assertFalse("Deleted text must not exist via PDFTextStripper", p1Text.contains("Remove This Clause"))
            assertFalse("Replaced text must not remain underneath", p1Text.contains("Confidential Draft 2025"))

            // Raw content stream forensics: prove deleted/replaced strings are physically gone from stream bytes
            val rawP1Stream = editedDoc.getPage(0).contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }
            assertFalse("Raw stream must not contain replaced text", rawP1Stream.contains("Confidential Draft"))
            assertFalse("Raw stream must not contain deleted text", rawP1Stream.contains("Remove This Clause"))

            stripper.startPage = 2; stripper.endPage = 2
            val p2Text = stripper.getText(editedDoc).replace(Regex("\\s+"), " ")
            assertTrue("Expected rotated replacement text, got: $p2Text", p2Text.contains("Rotated Updated Heading"))
            assertFalse("Original rotated text must be removed", p2Text.contains("Rotated Original Heading"))
        }
    }

    @Test
    fun permanentRedactionStripsTextOperatorsFormXObjectsPixelsAnnotationsMetadataAndIsNonRestorable() {
        val pdfFile = File(workDir, "sensitive_record.pdf")
        val origBytes: ByteArray
        val greenStamp = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }

        try {
            PDDocument().use { doc ->
                doc.documentInformation.apply {
                    author = "SecretAuthor"
                    title = "TopSecretDossier"
                    subject = "ConfidentialSSN"
                    keywords = "999-88-7777"
                }
                doc.documentCatalog.metadata = PDMetadata(doc, "<x:xmpmeta>SecretXmpPayload</x:xmpmeta>".byteInputStream())

                val page1 = PDPage(PDRectangle(600f, 800f))
                doc.addPage(page1)

                // Form XObject holding a secret token drawn at top-left
                val formStream = PDFormXObject(doc)
                formStream.bBox = PDRectangle(0f, 0f, 300f, 40f)
                formStream.resources = com.tom_roush.pdfbox.pdmodel.PDResources()
                formStream.cosObject.createOutputStream(COSName.FLATE_DECODE).use { fos ->
                    fos.write(
                        "BT /F1 12 Tf 10 15 Td (FormSecretToken) Tj ET".toByteArray(Charsets.ISO_8859_1)
                    )
                }
                formStream.resources.put(COSName.getPDFName("F1"), PDType1Font.HELVETICA_BOLD)

                val p1Img = LosslessFactory.createFromImage(doc, greenStamp)

                PDPageContentStream(doc, page1).use { cs ->
                    // Single Tj containing BOTH visible label and secret SSN on same baseline
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(50f, 700f) // visual top ~ 80..105 / 800 = 0.10..0.13
                    cs.showText("Account: 999-88-7777")
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(50f, 620f) // visual top ~ 165..185 / 800 = 0.21..0.23
                    cs.showText("KeepPublicSummary")
                    cs.endText()

                    // Draw raster image at PDF (100, 300) size (400 x 200) -> visual Y top = 300..500 / 800 = 0.375..0.625
                    cs.drawImage(p1Img, 100f, 300f, 400f, 200f)

                    // Draw Form XObject at (50, 740) -> visual Y top ~ 20..60 / 800 = 0.025..0.075
                    cs.saveGraphicsState()
                    cs.transform(Matrix.getTranslateInstance(50f, 740f))
                    cs.drawForm(formStream)
                    cs.restoreGraphicsState()
                }

                // Annotation inside redacted zone AND annotation outside
                val redactedNote = PDAnnotationText().apply {
                    rectangle = PDRectangle(50f, 690f, 200f, 30f)
                    contents = "PrivateReviewerNote"
                }
                val safeNote = PDAnnotationText().apply {
                    rectangle = PDRectangle(50f, 100f, 120f, 30f)
                    contents = "PublicNoteOutsideRedaction"
                }
                page1.annotations = listOf(redactedNote, safeNote)
                page1.cosObject.setItem(COSName.THUMB, COSStream())

                // Page 2 with same visual image color to confirm page 2 stays intact
                val page2 = PDPage(PDRectangle(600f, 800f))
                doc.addPage(page2)
                val p2Img = LosslessFactory.createFromImage(doc, greenStamp)
                PDPageContentStream(doc, page2).use { cs ->
                    cs.drawImage(p2Img, 100f, 300f, 400f, 200f)
                }

                doc.save(pdfFile)
            }
        } finally {
            greenStamp.recycle()
        }
        origBytes = pdfFile.readBytes()

        val uri = Uri.fromFile(pdfFile)
        val p1Inspection = PdfUtils.inspectPageTextBlocks(context, uri, pageNumber = 1)
        val accountBlock = p1Inspection.textBlocks.first { it.text.contains("999-88-7777") }
        val formBlock = p1Inspection.textBlocks.first { it.text.contains("FormSecretToken") }

        // Redact ONLY the SSN suffix portion of "Account: 999-88-7777", the Form XObject token, and center half of the red image
        val ssnRedactLeft = accountBlock.bounds.left + accountBlock.bounds.width * 0.42f
        val redactions = listOf(
            PdfRedactionRegion(
                id = "r_ssn",
                pageNumber = 1,
                bounds = PdfNormalizedRect(
                    left = ssnRedactLeft,
                    top = accountBlock.bounds.top - 0.005f,
                    right = accountBlock.bounds.right + 0.01f,
                    bottom = accountBlock.bounds.bottom + 0.005f
                )
            ),
            PdfRedactionRegion(
                id = "r_form",
                pageNumber = 1,
                bounds = PdfNormalizedRect(
                    left = formBlock.bounds.left - 0.01f,
                    top = formBlock.bounds.top - 0.005f,
                    right = formBlock.bounds.right + 0.01f,
                    bottom = formBlock.bounds.bottom + 0.005f
                )
            ),
            PdfRedactionRegion(
                id = "r_img_center",
                pageNumber = 1,
                // Image sits in PDF x=100..500 (u=0.166..0.833), y=300..500 (v=0.375..0.625)
                // Redact right half of the image: u=0.50..0.84, v=0.375..0.625
                bounds = PdfNormalizedRect(0.50f, 0.375f, 0.84f, 0.625f)
            )
        )

        val redactedOut = ByteArrayOutputStream()
        val exportResult = PdfUtils.exportEditedPdf(
            context = context,
            pdfUri = uri,
            contentOperations = emptyList(),
            redactions = redactions,
            annotationsByPage = emptyMap(),
            outputStream = redactedOut
        )

        assertTrue(exportResult.redactionsApplied == 3)
        assertTrue(exportResult.redactedTextOperatorsRemoved >= 1)
        assertTrue(exportResult.redactedImageRegionsZeroed >= 1)
        assertTrue(exportResult.redactedAnnotationsRemoved == 1)
        assertTrue(exportResult.metadataSanitized)

        // Original source file must remain 100% unmodified
        assertArrayEquals(origBytes, pdfFile.readBytes())

        // Reopen and run full forensic checks
        PDDocument.load(redactedOut.toByteArray()).use { redactedDoc ->
            // 1. Metadata & thumbnails sanitized
            assertTrue(redactedDoc.documentInformation.author.isNullOrBlank())
            assertTrue(redactedDoc.documentInformation.subject.isNullOrBlank())
            assertTrue(redactedDoc.documentInformation.keywords.isNullOrBlank())
            assertNull(redactedDoc.documentCatalog.cosObject.getItem(COSName.METADATA))

            val p1 = redactedDoc.getPage(0)
            assertNull(p1.cosObject.getItem(COSName.THUMB))

            // 2. Extracted text has zero redacted secrets while preserving neighbor "Account:" & "KeepPublicSummary"
            val stripper = PDFTextStripper().apply { startPage = 1; endPage = 1 }
            val p1Text = stripper.getText(redactedDoc)
            assertFalse("Redacted SSN must not be extractable", p1Text.contains("999-88-7777"))
            assertFalse("Redacted digits must not be extractable", p1Text.contains("7777"))
            assertFalse("Form XObject secret must not be extractable", p1Text.contains("FormSecretToken"))
            assertTrue("Non-redacted summary must remain, got: $p1Text", p1Text.contains("KeepPublicSummary"))
            assertTrue("Unredacted prefix 'Account:' should survive, got: $p1Text", p1Text.contains("Account:"))

            // 3. Raw decompressed content streams (page + Form XObjects) must contain ZERO redacted secret bytes
            val rawPageBytes = p1.contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }
            assertFalse("Raw stream leaked 999-88-7777", rawPageBytes.contains("999-88-7777"))
            assertFalse("Raw stream leaked 7777", rawPageBytes.contains("7777"))
            for (xName in p1.resources.xObjectNames) {
                val xo = p1.resources.getXObject(xName)
                if (xo is PDFormXObject) {
                    val formBytes = xo.contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }
                    assertFalse("Form XObject leaked FormSecretToken", formBytes.contains("FormSecretToken"))
                }
            }

            // 4. Intersecting /Annots removed while non-intersecting /Annots kept
            assertEquals(1, p1.annotations.size)
            assertEquals("PublicNoteOutsideRedaction", p1.annotations.first().contents)

            // 5. Embedded raster image pixels in redacted zone are permanently BLACK (0,0,0), not RED underneath!
            val p1ImageXObj = p1.resources.xObjectNames
                .mapNotNull { p1.resources.getXObject(it) as? PDImageXObject }
                .first()
            val outImgBmp = p1ImageXObj.image
            try {
                // Left half (x=25) was NOT redacted -> stays GREEN
                val unredactedPixel = outImgBmp.getPixel(25, 50)
                assertTrue(
                    "Unredacted left pixel should stay bright green, got ARGB=${Integer.toHexString(unredactedPixel)}",
                    Color.green(unredactedPixel) > 200
                )
                // Right half (x=150) WAS redacted -> overwritten permanently to black (0,0,0)
                val redactedPixel = outImgBmp.getPixel(150, 50)
                assertTrue(
                    "Redacted image pixel must be zeroed to black, got ARGB=${Integer.toHexString(redactedPixel)}",
                    Color.red(redactedPixel) < 15 && Color.green(redactedPixel) < 15 && Color.blue(redactedPixel) < 15
                )
            } finally {
                if (!outImgBmp.isRecycled) outImgBmp.recycle()
            }

            // Page 2 raster image remains untouched green
            val p2ImgObj = redactedDoc.getPage(1).resources.xObjectNames
                .mapNotNull { redactedDoc.getPage(1).resources.getXObject(it) as? PDImageXObject }
                .first()
            val p2Bmp = p2ImgObj.image
            try {
                val p2px = p2Bmp.getPixel(150, 50)
                assertTrue(
                    "Expected Page 2 image untouched green, got ARGB=${Integer.toHexString(p2px)} size=${p2Bmp.width}x${p2Bmp.height}",
                    Color.green(p2px) > 200
                )
            } finally {
                if (!p2Bmp.isRecycled) p2Bmp.recycle()
            }
        }
    }

    @Test
    fun editPdfScreenInspectsTextAndRequiresExplicitConfirmationBeforePermanentRedaction() {
        val pdfFile = File(workDir, "ui_redact_sample.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.LETTER)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Private Contract Number 8841")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                EditPdfScreen(onBack = {}, initialUri = Uri.fromFile(pdfFile))
            }
        }

        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("ui_redact_sample.pdf").fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithText("Rendering page 1...").fetchSemanticsNodes().isEmpty()
        }

        // Verify Edit Text mode inspects page text lazily cleanly
        composeTestRule.onNodeWithTag("edit_tool_edit_content").performScrollTo().performClick()
        composeTestRule.waitUntil(5_000) {
            composeTestRule.onAllNodesWithText("Tap any blue-outlined text block on the page (1 detected) to modify or delete it.")
                .fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Redact mode and drag a preview box
        composeTestRule.onNodeWithTag("edit_tool_redact").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performScrollTo().performTouchInput {
            swipe(
                start = Offset(width * 0.1f, height * 0.1f),
                end = Offset(width * 0.6f, height * 0.25f),
                durationMillis = 120
            )
        }

        composeTestRule.waitUntil(3_000) {
            composeTestRule.onAllNodesWithText("1 EDIT").fetchSemanticsNodes().isNotEmpty()
        }

        // Saving triggers explicit irreversible redaction confirmation dialog
        composeTestRule.onNodeWithTag("edit_pdf_save_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_pdf_redact_confirm_dialog").assertIsDisplayed()

        // Confirming runs export and transitions cleanly to completion card
        composeTestRule.onNodeWithTag("edit_pdf_redact_confirm_apply").performClick()
        composeTestRule.waitUntil(10_000) {
            composeTestRule.onAllNodesWithTag("tool_completion_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("tool_completion_card").assertIsDisplayed()
    }
}
