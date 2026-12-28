package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ocr.OfflineOcrEngine
import com.example.ocr.OfflineOcrRegistry
import com.example.ocr.OcrNormalizedBox
import com.example.ocr.OcrPageResult
import com.example.ocr.OcrRecognizedBlock
import com.example.ocr.OcrRecognizedLine
import com.example.pdfengine.PdfBoxDocumentEngine
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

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
class PdfToWordStructuralConversionTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfBoxDocumentEngine.ensureInitialized(context)
        OfflineOcrRegistry.reset()
        workDir = File(context.cacheDir, "pdf_word_struct_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        OfflineOcrRegistry.reset()
        workDir.deleteRecursively()
    }

    @Test
    fun convertsHeadingsBoldItalicAlignmentListsRuledTablesAndEmbeddedImagesWithValidOoxml() {
        val pdfFile = File(workDir, "rich_structural.pdf")
        val sampleBmp = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.rgb(32, 110, 210))
        }

        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4) // 595 x 842
                doc.addPage(page)
                val imgObj = JPEGFactory.createFromImage(doc, sampleBmp, 0.85f)

                PDPageContentStream(doc, page).use { cs ->
                    // Centered H1 heading
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 22f)
                    cs.newLineAtOffset(175f, 780f)
                    cs.showText("Annual Audit Report")
                    cs.endText()

                    // H2 left heading
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(54f, 735f)
                    cs.showText("Executive Summary")
                    cs.endText()

                    // Paragraph with inline bold & italic
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(54f, 708f)
                    cs.showText("Normal text ")
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 11f)
                    cs.showText("bold clause ")
                    cs.setFont(PDType1Font.HELVETICA_OBLIQUE, 11f)
                    cs.showText("italic note.")
                    cs.endText()

                    // Bullet & numbered list
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(64f, 675f)
                    cs.showText("- First bullet item")
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(64f, 656f)
                    cs.showText("1. Numbered milestone")
                    cs.endText()

                    // Ruled 2x2 table from y=540..610 (top=232..302 in visual space)
                    val colX = listOf(60f, 260f, 480f)
                    val rowY = listOf(610f, 575f, 540f)
                    for (y in rowY) {
                        cs.moveTo(colX.first(), y); cs.lineTo(colX.last(), y)
                    }
                    for (x in colX) {
                        cs.moveTo(x, rowY.last()); cs.lineTo(x, rowY.first())
                    }
                    cs.stroke()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                    cs.newLineAtOffset(72f, 588f); cs.showText("Item")
                    cs.newLineAtOffset(200f, 0f); cs.showText("Amount")
                    cs.endText()

                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10f)
                    cs.newLineAtOffset(72f, 553f); cs.showText("Hosting")
                    cs.newLineAtOffset(200f, 0f); cs.showText("$240.00")
                    cs.endText()

                    // Embedded image below table
                    cs.drawImage(imgObj, 60f, 360f, 180f, 120f)
                }
                doc.save(pdfFile)
            }
        } finally {
            sampleBmp.recycle()
        }

        val docxOut = ByteArrayOutputStream()
        val report = PdfUtils.convertPdfToWordWithReport(context, Uri.fromFile(pdfFile), docxOut)

        assertEquals(1, report.totalPages)
        assertTrue("Expected at least 1 ruled table detected, got ${report.tablesDetected}", report.tablesDetected >= 1)
        assertTrue("Expected at least 1 image embedded, got ${report.imagesEmbedded}", report.imagesEmbedded >= 1)
        assertTrue("Expected headings detected >= 2, got ${report.headingsDetected}", report.headingsDetected >= 2)

        val entries = unzipEntries(docxOut.toByteArray())
        val docXml = entries["word/document.xml"]?.decodeToString()
        val relsXml = entries["word/_rels/document.xml.rels"]?.decodeToString()
        val contentTypesXml = entries["[Content_Types].xml"]?.decodeToString()
        val stylesXml = entries["word/styles.xml"]?.decodeToString()

        assertNotNull(docXml)
        assertNotNull(relsXml)
        assertNotNull(contentTypesXml)
        assertNotNull(stylesXml)

        // All XML parts must parse cleanly as valid XML
        val dbFactory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val parsedDoc = dbFactory.newDocumentBuilder().parse(ByteArrayInputStream(docXml!!.toByteArray()))
        assertEquals("document", parsedDoc.documentElement.localName)
        dbFactory.newDocumentBuilder().parse(ByteArrayInputStream(relsXml!!.toByteArray()))
        dbFactory.newDocumentBuilder().parse(ByteArrayInputStream(contentTypesXml!!.toByteArray()))

        assertTrue("Missing Heading1 style in document.xml", docXml.contains("Heading1"))
        assertTrue("Missing Heading2 style in document.xml", docXml.contains("Heading2"))
        assertTrue("Missing bold <w:b/> run", docXml.contains("<w:b/>"))
        assertTrue("Missing italic <w:i/> run", docXml.contains("<w:i/>"))
        assertTrue("Missing centered alignment", docXml.contains("w:val=\"center\""))
        assertTrue("Missing ListParagraph style", docXml.contains("ListParagraph"))
        assertTrue("Missing <w:tbl> Word table", docXml.contains("<w:tbl>"))
        assertTrue("Missing table cell Hosting", docXml.contains("Hosting"))
        assertTrue("Missing table cell $240.00", docXml.contains("$240.00"))
        assertTrue("Missing <w:drawing> image blip", docXml.contains("<w:drawing>") && docXml.contains("<a:blip r:embed="))

        // Verify referenced media target actually exists in the DOCX ZIP
        assertTrue("document.xml.rels missing media image target", relsXml.contains("Target=\"media/image_1."))
        val mediaKeys = entries.keys.filter { it.startsWith("word/media/image_1.") }
        assertTrue("Expected embedded image file inside word/media/, keys=${entries.keys}", mediaKeys.isNotEmpty())
        assertTrue(entries[mediaKeys.first()]!!.isNotEmpty())
    }

    @Test
    fun preservesTwoColumnReadingOrderAndHandlesRotatedMultiPageLayouts() {
        val pdfFile = File(workDir, "multicolumn_rotated.pdf")
        PDDocument().use { doc ->
            // Page 1: two columns
            val p1 = PDPage(PDRectangle.LETTER) // 612 x 792
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                // Left column lines (x=48..260)
                val leftLines = listOf("LEFT_COL_LINE_1", "LEFT_COL_LINE_2", "LEFT_COL_LINE_3", "LEFT_COL_LINE_4")
                leftLines.forEachIndexed { i, text ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(48f, 700f - i * 24f)
                    cs.showText(text)
                    cs.endText()
                }
                // Right column lines overlapping vertically (x=340..560)
                val rightLines = listOf("RIGHT_COL_LINE_1", "RIGHT_COL_LINE_2", "RIGHT_COL_LINE_3", "RIGHT_COL_LINE_4")
                rightLines.forEachIndexed { i, text ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(340f, 700f - i * 24f)
                    cs.showText(text)
                    cs.endText()
                }
            }

            // Page 2: rotated 90 degrees
            val p2 = PDPage(PDRectangle.LETTER).apply { rotation = 90 }
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                cs.setTextMatrix(com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, 80f, 100f))
                cs.showText("Rotated Landscape Section")
                cs.endText()
            }
            doc.save(pdfFile)
        }

        val docxOut = ByteArrayOutputStream()
        val report = PdfUtils.convertPdfToWordWithReport(context, Uri.fromFile(pdfFile), docxOut)

        assertEquals(2, report.totalPages)
        assertTrue("Expected multi-column page detected", report.multiColumnPages >= 1)

        val entries = unzipEntries(docxOut.toByteArray())
        val docXml = entries["word/document.xml"]!!.decodeToString()

        val idxLeft4 = docXml.indexOf("LEFT_COL_LINE_4")
        val idxRight1 = docXml.indexOf("RIGHT_COL_LINE_1")
        assertTrue("Expected LEFT_COL_LINE_4 and RIGHT_COL_LINE_1 present", idxLeft4 >= 0 && idxRight1 >= 0)
        assertTrue(
            "Left column content should precede right column content in reading order ($idxLeft4 vs $idxRight1)",
            idxLeft4 < idxRight1
        )
        assertTrue("Expected explicit page break for page 2", docXml.contains("<w:br w:type=\"page\"/>"))
        assertTrue("Expected intact rotated heading text", docXml.contains("Rotated Landscape Section"))
    }

    @GraphicsMode(GraphicsMode.Mode.LEGACY)
    @Test
    fun detectsScannedPagesAndUsesOfflineOcrEngineWhenAvailableWhileWarningHonestWhenUnavailable() {
        val scannedPdf = File(workDir, "scanned_invoice.pdf")
        val scanBmp = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888).apply {
            val canvas = Canvas(this)
            canvas.drawColor(Color.WHITE)
        }
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val img = JPEGFactory.createFromImage(doc, scanBmp, 0.85f)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(img, 20f, 20f, 555f, 800f)
                }
                doc.save(scannedPdf)
            }
        } finally {
            scanBmp.recycle()
        }

        // 1. Default: Offline OCR not yet installed -> honest warning + image preserved
        val noOcrOut = ByteArrayOutputStream()
        val reportNoOcr = PdfUtils.convertPdfToWordWithReport(context, Uri.fromFile(scannedPdf), noOcrOut)
        assertEquals(1, reportNoOcr.scannedPagesDetected)
        assertEquals(0, reportNoOcr.ocrAppliedPages)
        assertEquals(1, reportNoOcr.ocrUnavailablePages)
        assertTrue("Expected preserved scanned page image", reportNoOcr.imagesEmbedded >= 1)
        assertTrue(
            "Expected explicit offline OCR unavailability warning",
            reportNoOcr.warnings.any { it.contains("Offline OCR", ignoreCase = true) }
        )

        val noOcrDocXml = unzipEntries(noOcrOut.toByteArray())["word/document.xml"]!!.decodeToString()
        assertTrue("Expected inline note on scanned page when OCR unavailable", noOcrDocXml.contains("Offline OCR"))

        // 2. Plugged-in Offline OCR engine -> recognized blocks inserted as structured editable Word text
        val mockOcrEngine = object : OfflineOcrEngine {
            override val engineId: String = "test_offline_ocr"
            override val displayName: String = "Test Offline OCR"
            override val isAvailable: Boolean = true
            override fun recognizePage(
                pageNumber: Int,
                pageBitmap: Bitmap,
                pageWidthPt: Float,
                pageHeightPt: Float
            ): OcrPageResult = OcrPageResult(
                pageNumber = pageNumber,
                blocks = listOf(
                    OcrRecognizedBlock(
                        lines = listOf(
                            OcrRecognizedLine(
                                text = "Scanned Invoice #9042",
                                bounds = OcrNormalizedBox(0.1f, 0.1f, 0.7f, 0.15f),
                                estimatedFontSizePt = 18f,
                                isBold = true
                            ),
                            OcrRecognizedLine(
                                text = "Total Due: $420.00",
                                bounds = OcrNormalizedBox(0.1f, 0.2f, 0.6f, 0.24f),
                                estimatedFontSizePt = 12f
                            )
                        ),
                        bounds = OcrNormalizedBox(0.1f, 0.1f, 0.7f, 0.24f)
                    )
                ),
                averageConfidence = 0.96f,
                engineName = displayName
            )
        }

        val withOcrOut = ByteArrayOutputStream()
        val reportWithOcr = PdfUtils.convertPdfToWordWithReport(
            context = context,
            pdfUri = Uri.fromFile(scannedPdf),
            outputStream = withOcrOut,
            ocrEngine = mockOcrEngine
        )
        assertEquals(1, reportWithOcr.scannedPagesDetected)
        assertEquals(1, reportWithOcr.ocrAppliedPages)
        assertEquals(0, reportWithOcr.ocrUnavailablePages)
        val ocrDocXml = unzipEntries(withOcrOut.toByteArray())["word/document.xml"]!!.decodeToString()
        assertTrue(ocrDocXml.contains("Scanned Invoice #9042"))
        assertTrue(ocrDocXml.contains("Total Due: $420.00"))

        // 3. UI verification on PdfToWordScreen showing honest warning callout on Stage 4
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToWordScreen(onBack = {}, initialUri = Uri.fromFile(scannedPdf))
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_to_word_action_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 15_000L) {
            composeTestRule.onAllNodesWithTag("tool_completion_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Word Document Ready!").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_word_warnings_callout").assertIsDisplayed()
    }

    private fun unzipEntries(zipBytes: ByteArray): Map<String, ByteArray> {
        val map = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                map[entry.name] = zis.readBytes()
                entry = zis.nextEntry
            }
        }
        return map
    }
}
