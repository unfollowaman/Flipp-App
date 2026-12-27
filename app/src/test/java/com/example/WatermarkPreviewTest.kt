package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w390dp-h844dp-xxhdpi",
    shadows = [
        WatermarkPreviewTest.ShadowPdfRendererImpl::class,
        WatermarkPreviewTest.ShadowPdfRendererPageImpl::class
    ]
)
class WatermarkPreviewTest {

    @Implements(PdfRenderer::class)
    class ShadowPdfRendererImpl {
        private var pages: Int = 1
        private var pageW: Int = 595
        private var pageH: Int = 842

        @Implementation
        fun __constructor__(input: ParcelFileDescriptor) {
            PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
            try {
                PDDocument.load(FileInputStream(input.fileDescriptor)).use { doc ->
                    if (doc.isEncrypted) throw SecurityException("Encrypted PDF")
                    pages = doc.numberOfPages.coerceAtLeast(1)
                    val rect = doc.getPage(0).mediaBox
                    pageW = rect.width.toInt().coerceAtLeast(100)
                    pageH = rect.height.toInt().coerceAtLeast(100)
                }
            } catch (_: InvalidPasswordException) {
                throw SecurityException("Encrypted PDF")
            }
        }

        @Implementation
        fun getPageCount(): Int = pages

        @Implementation
        fun openPage(index: Int): PdfRenderer.Page {
            if (index !in 0 until pages) throw IllegalArgumentException("Invalid page index $index")
            val pageShadow = Shadow.newInstanceOf(PdfRenderer.Page::class.java)
            val shadow = Shadow.extract<ShadowPdfRendererPageImpl>(pageShadow)
            shadow.pageNum = index + 1
            shadow.pageWidthPx = pageW
            shadow.pageHeightPx = pageH
            return pageShadow
        }

        @Implementation
        fun close() = Unit
    }

    @Implements(PdfRenderer.Page::class)
    class ShadowPdfRendererPageImpl {
        var pageNum: Int = 1
        var pageWidthPx: Int = 595
        var pageHeightPx: Int = 842

        @Implementation
        fun getWidth(): Int = pageWidthPx

        @Implementation
        fun getHeight(): Int = pageHeightPx

        @Implementation
        fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) {
            val canvas = Canvas(destination)
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply { color = Color.DKGRAY }
            canvas.drawRect(14f, 14f, destination.width - 14f, destination.height * 0.18f, paint)
        }

        @Implementation
        fun close() = Unit
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var tempDir: File
    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        tempDir = Files.createTempDirectory("watermark_preview_test_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createPdf(name: String, pages: Int): Uri {
        PDFBoxResourceLoader.init(appContext)
        val file = File(tempDir, name)
        PDDocument().use { doc ->
            for (pageNum in 1..pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 750f)
                    cs.showText("Flipp Watermark Preview Page $pageNum")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun createSampleJpeg(name: String, width: Int, height: Int): Uri {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.LTGRAY)
        FileOutputStream(file).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, fos)
        }
        bmp.recycle()
        return Uri.fromFile(file)
    }

    @Test
    fun addWatermarkScreen_pdfPreviewMaintainsVisualHierarchy_updatesLiveAndStepsPages() {
        val pdfUri = createPdf("quarterly_draft.pdf", pages = 4)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                AddWatermarkScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(hasText("quarterly_draft.pdf")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("watermark_preview_card").assertExists()
        composeTestRule.onNodeWithTag("watermark_preview_sheet").assertExists()
        composeTestRule.onNodeWithTag("watermark_preview_canvas", useUnmergedTree = true).assertExists()

        // Verify strict visual hierarchy: Document Card -> Live Preview Card -> Config Input -> Apply CTA
        val docBounds = composeTestRule.onNodeWithText("quarterly_draft.pdf").fetchSemanticsNode().boundsInRoot
        val previewBounds = composeTestRule.onNodeWithTag("watermark_preview_card").fetchSemanticsNode().boundsInRoot
        val inputBounds = composeTestRule.onNodeWithTag("watermark_text_input").fetchSemanticsNode().boundsInRoot
        val ctaBounds = composeTestRule.onNodeWithTag("watermark_apply_button").fetchSemanticsNode().boundsInRoot

        assertTrue(
            "Preview card should sit below selected file card (docTop=${docBounds.top}, previewTop=${previewBounds.top})",
            previewBounds.top > docBounds.bottom
        )
        assertTrue(
            "Config controls should sit below live preview card (previewBottom=${previewBounds.bottom}, inputTop=${inputBounds.top})",
            inputBounds.top > previewBounds.bottom
        )
        assertTrue(
            "Sticky CTA should anchor below config controls",
            ctaBounds.top > inputBounds.bottom
        )

        // Verify initial state & live summary updates
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("Diagonal", substring = true)
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("48 pt", substring = true)
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("35%", substring = true)
        composeTestRule.onNodeWithTag("watermark_preview_page_indicator").assertTextContains("1 / 4", substring = true)

        // Step preview page forward and backward
        composeTestRule.onNodeWithTag("watermark_preview_next_page").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_page_indicator").assertTextContains("2 / 4", substring = true)

        composeTestRule.onNodeWithTag("watermark_preview_prev_page").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_page_indicator").assertTextContains("1 / 4", substring = true)

        // Switch placement mode and verify live preview summary updates
        composeTestRule.onNodeWithTag("watermark_placement_tiled").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("Tiled", substring = true)

        composeTestRule.onNodeWithTag("watermark_placement_center").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("Center", substring = true)

        // Clearing text shows helpful prompt cleanly; restoring text removes it
        composeTestRule.onNodeWithTag("watermark_text_input").performTextReplacement("")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_empty_notice").assertExists()

        composeTestRule.onNodeWithTag("watermark_text_input").performTextReplacement("APPROVED")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_empty_notice").assertDoesNotExist()

        // Tap preview sheet to open enlarged inspection modal and close cleanly
        val inlineHeight = composeTestRule.onNodeWithTag("watermark_preview_sheet").fetchSemanticsNode().boundsInRoot.height
        composeTestRule.onNodeWithTag("watermark_preview_sheet").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("watermark_preview_dialog").assertExists()
        val dialogHeight = composeTestRule.onNodeWithTag("watermark_preview_dialog_sheet").fetchSemanticsNode().boundsInRoot.height
        assertTrue(
            "Expected enlarged dialog preview height ($dialogHeight) > inline height ($inlineHeight)",
            dialogHeight > inlineHeight
        )
        composeTestRule.onNodeWithTag("watermark_preview_dialog_close").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_dialog").assertDoesNotExist()
    }

    @Test
    fun addWatermarkScreen_imageTargetShowsLivePreview_forTextAndLogoModes() {
        val imageUri = createSampleJpeg("landscape_sample.jpg", width = 480, height = 300)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                AddWatermarkScreen(onBack = {}, initialUri = imageUri)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(hasText("landscape_sample.jpg")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("watermark_preview_card").assertExists()
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("Text", substring = true)
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("35%", substring = true)

        // Landscape photo should yield wider-than-tall preview sheet once decoded
        var lastWidth = 0f
        var lastHeight = 0f
        try {
            composeTestRule.waitUntil(timeoutMillis = 10_000) {
                val bounds = composeTestRule.onNodeWithTag("watermark_preview_sheet").fetchSemanticsNode().boundsInRoot
                lastWidth = bounds.width
                lastHeight = bounds.height
                bounds.width > bounds.height
            }
        } catch (e: Throwable) {
            throw AssertionError("Expected width > height for landscape preview, got ${lastWidth}x${lastHeight}", e)
        }

        // Switching to Image logo without picking a logo shows helpful prompt inside preview
        composeTestRule.onNodeWithText("Image logo").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("watermark_preview_summary").assertTextContains("Logo", substring = true)
        composeTestRule.onNodeWithTag("watermark_preview_empty_notice").assertExists()
    }
}
