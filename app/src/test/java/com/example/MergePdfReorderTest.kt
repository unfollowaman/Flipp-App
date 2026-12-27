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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.core.app.ApplicationProvider
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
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
        MergePdfReorderTest.ShadowPdfRendererImpl::class,
        MergePdfReorderTest.ShadowPdfRendererPageImpl::class
    ]
)
class MergePdfReorderTest {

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
            canvas.drawRect(12f, 12f, destination.width - 12f, destination.height * 0.2f, paint)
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
        tempDir = Files.createTempDirectory("merge_reorder_test_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
        appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("merged_pdf_") }
            .forEach { it.delete() }
    }

    private fun createPdf(name: String, pages: Int, marker: String): Uri {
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
                    cs.showText("$marker PAGE_$pageNum")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun assertQueueSlotContainsText(slotIndex: Int, expectedText: String) {
        composeTestRule.onNode(
            hasTestTag("merge_queue_item_$slotIndex") and hasText(expectedText, substring = true)
        ).assertExists()
    }

    @Test
    fun mergePdfScreen_removesArrowButtons_andShowsLiftReorderControls() {
        val alpha = createPdf("alpha.pdf", 1, "ALPHA")
        val beta = createPdf("beta.pdf", 2, "BETA")
        val gamma = createPdf("gamma.pdf", 3, "GAMMA")

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MergePdfScreen(onBack = {}, initialUris = listOf(alpha, beta, gamma))
            }
        }
        composeTestRule.waitForIdle()

        // Up/down arrow controls must no longer exist
        composeTestRule.onAllNodesWithContentDescription("Move file", substring = true, ignoreCase = false)
            .assertCountEquals(0)
        composeTestRule.onAllNodesWithContentDescription("up", substring = true, ignoreCase = true)
            .assertCountEquals(0)
        composeTestRule.onAllNodesWithContentDescription("down", substring = true, ignoreCase = true)
            .assertCountEquals(0)

        composeTestRule.onNodeWithTag("merge_reorder_hint").assertExists()
        for (i in 0..2) {
            composeTestRule.onNodeWithTag("merge_drag_handle_$i", useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("merge_remove_item_$i").assertExists()
        }
        assertQueueSlotContainsText(0, "alpha.pdf")
        assertQueueSlotContainsText(1, "beta.pdf")
        assertQueueSlotContainsText(2, "gamma.pdf")
    }

    @Test
    fun mergePdfScreen_tapToLiftAndTapSlotToPlace_reordersQueueAndMergesInNewOrder() {
        val alpha = createPdf("alpha.pdf", 1, "UNIQUE_ALPHA")
        val beta = createPdf("beta.pdf", 2, "UNIQUE_BETA")
        val gamma = createPdf("gamma.pdf", 3, "UNIQUE_GAMMA")

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MergePdfScreen(onBack = {}, initialUris = listOf(alpha, beta, gamma))
            }
        }
        composeTestRule.waitForIdle()

        // Step 1: Tap tile 0 to lift it up
        composeTestRule.onNodeWithTag("merge_queue_item_0").performClick()
        composeTestRule.waitForIdle()

        val liftedState = composeTestRule.onNodeWithTag("merge_queue_item_0")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.StateDescription)
        assertTrue(
            "Expected tile 0 to announce lifted state, got: $liftedState",
            liftedState?.contains("Lifted") == true
        )
        composeTestRule.onNodeWithTag("merge_place_badge_0", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("merge_place_badge_1", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("merge_place_badge_2", useUnmergedTree = true).assertExists()

        // Step 2: Tap target slot 2 to place alpha.pdf at index 2 -> [beta, gamma, alpha]
        composeTestRule.onNodeWithTag("merge_queue_item_2").performClick()
        composeTestRule.waitForIdle()

        assertQueueSlotContainsText(0, "beta.pdf")
        assertQueueSlotContainsText(1, "gamma.pdf")
        assertQueueSlotContainsText(2, "alpha.pdf")
        composeTestRule.onNodeWithTag("merge_place_badge_1", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("merge_place_badge_2", useUnmergedTree = true).assertDoesNotExist()

        // Step 3: Tap tile 1 to lift, then tap tile 1 again to drop in place
        composeTestRule.onNodeWithTag("merge_queue_item_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("merge_place_badge_0", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("merge_queue_item_1").performClick()
        composeTestRule.waitForIdle()

        assertQueueSlotContainsText(0, "beta.pdf")
        assertQueueSlotContainsText(1, "gamma.pdf")
        assertQueueSlotContainsText(2, "alpha.pdf")
        composeTestRule.onNodeWithTag("merge_place_badge_0", useUnmergedTree = true).assertDoesNotExist()

        // Step 4: Merge and verify actual PDF page order matches [beta(2), gamma(3), alpha(1)]
        composeTestRule.onNodeWithTag("merge_action_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodes(hasText("Merge Complete!")).fetchSemanticsNodes().isNotEmpty()
        }

        val mergedFile = appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("merged_pdf_") && it.name.endsWith(".pdf") }
            .maxByOrNull { it.lastModified() }
        assertNotNull("Expected merged output artifact in cacheDir", mergedFile)

        PDDocument.load(mergedFile!!).use { doc ->
            assertEquals(6, doc.numberOfPages)
            val s = PDFTextStripper()
            s.startPage = 1; s.endPage = 1
            assertTrue(s.getText(doc).contains("UNIQUE_BETA"))
            s.startPage = 3; s.endPage = 3
            assertTrue(s.getText(doc).contains("UNIQUE_GAMMA"))
            s.startPage = 6; s.endPage = 6
            assertTrue(s.getText(doc).contains("UNIQUE_ALPHA"))
        }
    }

    @Test
    fun mergePdfScreen_dragHandleVerticalDrag_reordersLiveInQueue() {
        val alpha = createPdf("alpha.pdf", 1, "ALPHA")
        val beta = createPdf("beta.pdf", 2, "BETA")
        val gamma = createPdf("gamma.pdf", 3, "GAMMA")

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MergePdfScreen(onBack = {}, initialUris = listOf(alpha, beta, gamma))
            }
        }
        composeTestRule.waitForIdle()

        val rowHeight = composeTestRule.onNodeWithTag("merge_queue_item_0")
            .fetchSemanticsNode()
            .boundsInRoot
            .height
        val handleBounds = composeTestRule.onNodeWithTag("merge_drag_handle_0", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot

        composeTestRule.onNodeWithTag("merge_drag_handle_0", useUnmergedTree = true).performTouchInput {
            swipeDown(
                startY = handleBounds.height / 2f,
                endY = (handleBounds.height / 2f) + (rowHeight * 2.4f),
                durationMillis = 450
            )
        }
        composeTestRule.waitForIdle()

        assertQueueSlotContainsText(0, "beta.pdf")
        assertQueueSlotContainsText(1, "gamma.pdf")
        assertQueueSlotContainsText(2, "alpha.pdf")
        composeTestRule.onNodeWithTag("merge_place_badge_0", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("merge_place_badge_1", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun mergePdfScreen_removingLiftedItem_clearsLiftStateSafely() {
        val alpha = createPdf("alpha.pdf", 1, "ALPHA")
        val beta = createPdf("beta.pdf", 2, "BETA")
        val gamma = createPdf("gamma.pdf", 3, "GAMMA")

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MergePdfScreen(onBack = {}, initialUris = listOf(alpha, beta, gamma))
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("merge_queue_item_0").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("merge_place_badge_1", useUnmergedTree = true).assertExists()

        composeTestRule.onNodeWithTag("merge_remove_item_0").performClick()
        composeTestRule.waitForIdle()

        assertQueueSlotContainsText(0, "beta.pdf")
        assertQueueSlotContainsText(1, "gamma.pdf")
        composeTestRule.onNodeWithTag("merge_place_badge_0", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("merge_place_badge_1", useUnmergedTree = true).assertDoesNotExist()
    }
}
