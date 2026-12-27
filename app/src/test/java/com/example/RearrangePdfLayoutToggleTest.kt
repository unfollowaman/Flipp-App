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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.RearrangePageGridView
import com.example.ui.components.RearrangePageListView
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.runBlocking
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
        RearrangePdfLayoutToggleTest.ShadowPdfRendererImpl::class,
        RearrangePdfLayoutToggleTest.ShadowPdfRendererPageImpl::class
    ]
)
class RearrangePdfLayoutToggleTest {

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
            canvas.drawRect(12f, 12f, destination.width - 12f, destination.height * 0.25f, paint)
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
        tempDir = Files.createTempDirectory("rearrange_toggle_test_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
        appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("reordered_document_") }
            .forEach { it.delete() }
    }

    private fun createNumberedPdf(name: String, pages: Int): Uri {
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
                    cs.showText("MARKER_PAGE_$pageNum")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    private fun assertTagShowsText(tag: String, expected: String) {
        composeTestRule.onNode(
            hasTestTag(tag) and hasText(expected, substring = true)
        ).assertExists()
    }

    @Test
    fun rearrangePdfScreen_switchesBetweenListAndGrid_andPreservesPageOrder() {
        val pdfUri = createNumberedPdf("sample_4_pages.pdf", 4)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                RearrangePdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitForIdle()

        // Default is List arrangement
        composeTestRule.onNodeWithTag("rearrange_layout_toggle").assertExists()
        composeTestRule.onNodeWithTag("rearrange_view_list").assertIsSelected()
        composeTestRule.onNodeWithTag("rearrange_view_grid").assertIsNotSelected()
        composeTestRule.onNodeWithTag("rearrange_list_container").assertExists()
        composeTestRule.onNodeWithTag("rearrange_grid_container").assertDoesNotExist()

        // Move slot 0 (Page 1) down -> [2, 1, 3, 4]
        composeTestRule.onNodeWithTag("rearrange_list_down_0", useUnmergedTree = true).performClick()
        composeTestRule.waitForIdle()
        assertTagShowsText("rearrange_page_row_0", "Page 2")
        assertTagShowsText("rearrange_page_row_1", "Page 1")

        // Switch to Grid arrangement and verify reordered state is preserved
        composeTestRule.onNodeWithTag("rearrange_view_grid").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rearrange_view_grid").assertIsSelected()
        composeTestRule.onNodeWithTag("rearrange_view_list").assertIsNotSelected()
        composeTestRule.onNodeWithTag("rearrange_grid_container").assertExists()
        composeTestRule.onNodeWithTag("rearrange_list_container").assertDoesNotExist()

        assertTagShowsText("rearrange_grid_item_0", "Page 2")
        assertTagShowsText("rearrange_grid_item_1", "Page 1")
        assertTagShowsText("rearrange_grid_item_2", "Page 3")
        assertTagShowsText("rearrange_grid_item_3", "Page 4")

        // Switch back to List arrangement and confirm order still matches [2, 1, 3, 4]
        composeTestRule.onNodeWithTag("rearrange_view_list").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rearrange_list_container").assertExists()
        assertTagShowsText("rearrange_page_row_0", "Page 2")
        assertTagShowsText("rearrange_page_row_1", "Page 1")
    }

    @Test
    fun rearrangePdfScreen_gridModeReorderAndSave_writesPdfInNewOrder() {
        val pdfUri = createNumberedPdf("sample_grid_save.pdf", 4)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                RearrangePdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitForIdle()

        // Switch to Grid arrangement
        composeTestRule.onNodeWithTag("rearrange_view_grid").performClick()
        composeTestRule.waitForIdle()

        // Tap grid card 0 (Page 1) to lift it, verify Place badges on target slots, then tap card 3 -> [2, 3, 4, 1]
        composeTestRule.onNodeWithTag("rearrange_grid_item_0").performClick()
        composeTestRule.waitForIdle()

        val liftedState = composeTestRule.onNodeWithTag("rearrange_grid_item_0")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.StateDescription)
        assertTrue(
            "Expected lifted grid card state description, got $liftedState",
            liftedState?.contains("Lifted") == true
        )
        composeTestRule.onNodeWithTag("rearrange_place_badge_0", useUnmergedTree = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("rearrange_place_badge_3", useUnmergedTree = true).assertExists()

        composeTestRule.onNodeWithTag("rearrange_grid_item_3")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertTagShowsText("rearrange_grid_item_0", "Page 2")
        assertTagShowsText("rearrange_grid_item_1", "Page 3")
        assertTagShowsText("rearrange_grid_item_2", "Page 4")
        assertTagShowsText("rearrange_grid_item_3", "Page 1")

        // Also shift slot 0 (Page 2) later via grid arrow -> [3, 2, 4, 1]
        composeTestRule.onNodeWithTag("rearrange_grid_next_0", useUnmergedTree = true)
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertTagShowsText("rearrange_grid_item_0", "Page 3")
        assertTagShowsText("rearrange_grid_item_1", "Page 2")
        assertTagShowsText("rearrange_grid_item_2", "Page 4")
        assertTagShowsText("rearrange_grid_item_3", "Page 1")

        // Save new order and verify actual output PDF pages
        composeTestRule.onNodeWithTag("rearrange_save_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodes(hasText("Pages Reordered!")).fetchSemanticsNodes().isNotEmpty()
        }

        val outFile = appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("reordered_document_") && it.name.endsWith(".pdf") }
            .maxByOrNull { it.lastModified() }
        assertNotNull("Expected reordered PDF artifact in cacheDir", outFile)

        PDDocument.load(outFile!!).use { doc ->
            assertEquals(4, doc.numberOfPages)
            val s = PDFTextStripper()
            s.startPage = 1; s.endPage = 1
            assertTrue(s.getText(doc).contains("MARKER_PAGE_3"))
            s.startPage = 2; s.endPage = 2
            assertTrue(s.getText(doc).contains("MARKER_PAGE_2"))
            s.startPage = 3; s.endPage = 3
            assertTrue(s.getText(doc).contains("MARKER_PAGE_4"))
            s.startPage = 4; s.endPage = 4
            assertTrue(s.getText(doc).contains("MARKER_PAGE_1"))
        }
    }

    @Test
    fun rearrangePdfScreen_oddPageGrid_andTouchTargetsMeetMinimumSize() {
        val pdfUri = createNumberedPdf("sample_3_pages.pdf", 3)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                RearrangePdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitForIdle()

        val density = appContext.resources.displayMetrics.density
        val minPx = 48f * density - 1f

        val listToggleBounds = composeTestRule.onNodeWithTag("rearrange_view_list").fetchSemanticsNode().boundsInRoot
        val gridToggleBounds = composeTestRule.onNodeWithTag("rearrange_view_grid").fetchSemanticsNode().boundsInRoot
        assertTrue("List toggle width ${listToggleBounds.width} < 48dp", listToggleBounds.width >= minPx)
        assertTrue("List toggle height ${listToggleBounds.height} < 48dp", listToggleBounds.height >= minPx)
        assertTrue("Grid toggle width ${gridToggleBounds.width} < 48dp", gridToggleBounds.width >= minPx)
        assertTrue("Grid toggle height ${gridToggleBounds.height} < 48dp", gridToggleBounds.height >= minPx)

        composeTestRule.onNodeWithTag("rearrange_view_grid").performClick()
        composeTestRule.waitForIdle()

        assertTagShowsText("rearrange_grid_item_2", "Page 3")
        val prevBtnBounds = composeTestRule.onNodeWithTag("rearrange_grid_prev_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val nextBtnBounds = composeTestRule.onNodeWithTag("rearrange_grid_next_1", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue("Grid prev button touch width ${prevBtnBounds.width} < 48dp", prevBtnBounds.width >= minPx)
        assertTrue("Grid prev button touch height ${prevBtnBounds.height} < 48dp", prevBtnBounds.height >= minPx)
        assertTrue("Grid next button touch width ${nextBtnBounds.width} < 48dp", nextBtnBounds.width >= minPx)
        assertTrue("Grid next button touch height ${nextBtnBounds.height} < 48dp", nextBtnBounds.height >= minPx)
    }

    @Test
    fun streamPdfThumbnailsProgressive_emitsFirstTwoPagesImmediatelyThenStreamsRemainingBatches() {
        val pdfUri = createNumberedPdf("stream_10_pages.pdf", 10)
        val emittedBatches = mutableListOf<List<Int>>()
        val collected = mutableMapOf<Int, Bitmap>()

        runBlocking {
            streamPdfThumbnailsProgressive(
                context = appContext,
                pdfUri = pdfUri,
                maxPages = 10,
                firstBatchSize = 2,
                batchSize = 3,
                maxThumbEdge = 240
            ) { batch, totalCount ->
                assertEquals(10, totalCount)
                emittedBatches.add(batch.keys.sorted())
                collected.putAll(batch)
            }
        }

        try {
            assertEquals("Expected first batch to deliver pages 0 and 1 immediately", listOf(0, 1), emittedBatches.first())
            assertEquals(listOf(listOf(0, 1), listOf(2, 3, 4), listOf(5, 6, 7), listOf(8, 9)), emittedBatches)
            assertEquals(10, collected.size)
            assertTrue(collected.values.all { !it.isRecycled && it.width > 0 && it.height > 0 })
        } finally {
            collected.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    @Test
    fun progressivePageViews_showShimmerPlaceholdersThenRevealThumbnailsAsBatchesArrive() {
        val thumbnails = mutableStateMapOf<Int, Bitmap>()
        val isLoading = mutableStateOf(true)
        val useGrid = mutableStateOf(false)
        val createdBitmaps = mutableListOf<Bitmap>()

        try {
            composeTestRule.setContent {
                MyApplicationTheme(darkTheme = false) {
                    val colors = FlippTheme.colors
                    if (useGrid.value) {
                        RearrangePageGridView(
                            pageOrderList = listOf(1, 2, 3, 4),
                            thumbnails = thumbnails,
                            totalPages = 4,
                            activeLiftedIndex = null,
                            canReorder = true,
                            badgePalette = listOf(colors.candyYellow, colors.candyPink, colors.candyBlue, colors.candyMint),
                            onCardTap = {},
                            onMovePage = { _, _ -> },
                            isLoadingPreviews = isLoading.value,
                            revealToken = 1
                        )
                    } else {
                        RearrangePageListView(
                            pageOrderList = listOf(1, 2, 3, 4),
                            thumbnails = thumbnails,
                            totalPages = 4,
                            activeLiftedIndex = null,
                            canReorder = true,
                            badgePalette = listOf(colors.candyYellow, colors.candyPink, colors.candyBlue, colors.candyMint),
                            onCardTap = {},
                            onMovePage = { _, _ -> },
                            isLoadingPreviews = isLoading.value,
                            revealToken = 1
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // Before thumbnails arrive, shimmer skeletons occupy all 4 slots cleanly in List view
            for (slot in 0 until 4) {
                composeTestRule.onNodeWithTag("rearrange_list_preview_loading_$slot", useUnmergedTree = true).assertExists()
            }

            // Simulate first instant batch (pages 1 & 2) arriving
            val b0 = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).also { createdBitmaps.add(it) }
            val b1 = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).also { createdBitmaps.add(it) }
            thumbnails[0] = b0
            thumbnails[1] = b1
            composeTestRule.waitForIdle()

            composeTestRule.onNode(hasContentDescription("Preview of original page 1"), useUnmergedTree = true).assertExists()
            composeTestRule.onNode(hasContentDescription("Preview of original page 2"), useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("rearrange_list_preview_loading_2", useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("rearrange_list_preview_loading_3", useUnmergedTree = true).assertExists()

            // Switch to Grid mid-stream: pages 1 & 2 show previews, 3 & 4 show Grid shimmer placeholders
            useGrid.value = true
            composeTestRule.waitForIdle()
            composeTestRule.onNode(hasContentDescription("Preview of original page 1"), useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("rearrange_grid_preview_loading_2", useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("rearrange_grid_preview_loading_3", useUnmergedTree = true).assertExists()

            // Simulate final batch arriving
            val b2 = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).also { createdBitmaps.add(it) }
            val b3 = Bitmap.createBitmap(80, 100, Bitmap.Config.ARGB_8888).also { createdBitmaps.add(it) }
            thumbnails[2] = b2
            thumbnails[3] = b3
            isLoading.value = false
            composeTestRule.waitForIdle()

            composeTestRule.onNode(hasContentDescription("Preview of original page 3"), useUnmergedTree = true).assertExists()
            composeTestRule.onNode(hasContentDescription("Preview of original page 4"), useUnmergedTree = true).assertExists()
            composeTestRule.onNodeWithTag("rearrange_grid_preview_loading_0", useUnmergedTree = true).assertDoesNotExist()
        } finally {
            createdBitmaps.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    @Test
    fun rearrangePdfScreen_multiPage12Pages_streamsAllPreviewsInListAndGridModes() {
        val pdfUri = createNumberedPdf("sample_12_pages.pdf", 12)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                RearrangePdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodesWithContentDescription("Preview of original page 1", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodes(hasText("12 PAGES")).fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rearrange_view_grid").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("rearrange_grid_container").assertExists()
        composeTestRule.onNode(hasContentDescription("Preview of original page 1"), useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag("rearrange_grid_container").performScrollToIndex(11)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("rearrange_grid_item_11").assertExists()
    }
}
