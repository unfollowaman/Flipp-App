package com.example.scanner

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.PagePoint
import com.example.PdfStroke
import com.example.scanner.ui.PdfScannerScreen
import com.example.ui.theme.MyApplicationTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfScannerViewModelAndUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createTempTestImage(cacheDir: File, name: String): File {
        val file = File(cacheDir, name)
        val bmp = Bitmap.createBitmap(120, 160, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(android.graphics.Color.WHITE)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun viewModelManagesMultiPageOrderRotateDuplicateReplaceDeleteAndAnnotationUndoRedo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined
        )
        val op = vm.ensureSessionOperation(context.cacheDir)
        val img1 = createTempTestImage(op.directory, "p1.png")
        val img2 = createTempTestImage(op.directory, "p2.png")
        val img3 = createTempTestImage(op.directory, "p3.png")

        val page1 = ScannedPage(source = ScannedPageSource.ImageFile(img1), sourceLabel = "Page A")
        val page2 = ScannedPage(source = ScannedPageSource.ImageFile(img2), sourceLabel = "Page B")
        vm.insertOrReplacePage(page1, null, openEdit = false)
        vm.insertOrReplacePage(page2, null, openEdit = false)
        assertEquals(listOf("Page A", "Page B"), vm.uiState.value.pages.map { it.sourceLabel })

        // Reorder
        vm.movePage(0, 1)
        assertEquals(listOf("Page B", "Page A"), vm.uiState.value.pages.map { it.sourceLabel })

        // Rotate
        vm.rotatePage(page1.id)
        assertEquals(90, vm.uiState.value.pages.first { it.id == page1.id }.normalizedRotation)

        // Duplicate
        vm.duplicatePage(page2.id)
        assertEquals(3, vm.uiState.value.pages.size)
        assertEquals("Page B (Copy)", vm.uiState.value.pages[1].sourceLabel)

        // Replace in place
        val replacement = ScannedPage(source = ScannedPageSource.ImageFile(img3), sourceLabel = "Replacement")
        vm.insertOrReplacePage(replacement, replacingId = page1.id, openEdit = false)
        assertEquals("Replacement", vm.uiState.value.pages.last().sourceLabel)

        // Annotations: draw -> erase -> undo -> redo
        vm.navigateToStep(ScannerStep.PAGE_ANNOTATE, replacement.id)
        val stroke = PdfStroke(
            points = listOf(PagePoint(0.2f, 0.2f), PagePoint(0.6f, 0.6f)),
            colorArgb = ScannerPenPalette.INK_BLUE,
            width = 0.02f
        )
        vm.addAnnotationStroke(stroke)
        assertEquals(1, vm.uiState.value.activePage!!.annotations.strokes.size)

        vm.eraseAnnotationAt(PagePoint(0.4f, 0.4f))
        assertEquals(0, vm.uiState.value.activePage!!.annotations.strokes.size)

        vm.undoAnnotation()
        assertEquals(1, vm.uiState.value.activePage!!.annotations.strokes.size)

        vm.redoAnnotation()
        assertEquals(0, vm.uiState.value.activePage!!.annotations.strokes.size)

        // Delete page
        vm.deletePage(replacement.id)
        assertEquals(2, vm.uiState.value.pages.size)

        // Session reset cleans up temporary scratch directory
        val sessionDir = op.directory
        vm.resetSession()
        assertTrue(vm.uiState.value.pages.isEmpty())
        assertFalse("Scratch operation directory should be deleted on session reset", sessionDir.exists())
    }

    @Test
    fun cameraPermissionDeniedShowsRationaleAndImportFallback() {
        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfScannerScreen(
                    onBack = {},
                    viewModel = vm,
                    cameraPermissionOverride = false
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("camera_permission_card").assertExists()
        composeTestRule.onNodeWithTag("grant_camera_permission_button").assertExists()
        composeTestRule.onNodeWithTag("permission_import_fallback_button").assertExists()
        vm.resetSession()
    }

    @Test
    fun fullScannerUiWorkflowNavigatesEditReviewAnnotateExportAndDiscardDialog() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = PdfScannerViewModel(
            ioDispatcher = Dispatchers.Unconfined,
            computeDispatcher = Dispatchers.Unconfined
        )
        val op = vm.ensureSessionOperation(context.cacheDir)
        val img = createTempTestImage(op.directory, "ui_scan.png")
        val page = ScannedPage(
            source = ScannedPageSource.ImageFile(img),
            detectedQuad = DocumentQuad.DEFAULT_INSET,
            cropQuad = DocumentQuad.DEFAULT_INSET,
            sourceLabel = "Scan 1"
        )
        vm.insertOrReplacePage(page, replacingId = null, openEdit = true)

        var exited = false
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfScannerScreen(
                    onBack = { exited = true },
                    viewModel = vm,
                    cameraPermissionOverride = false
                )
            }
        }
        composeTestRule.waitForIdle()

        // Stage A: Page Edit (Crop & Enhance tabs)
        composeTestRule.onNodeWithTag("scanner_page_edit_screen").assertExists()
        composeTestRule.onNodeWithTag("crop_quad_canvas").assertExists()
        composeTestRule.onNodeWithTag("page_edit_tab_enhance").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("enhance_preset_black_white").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("slider_threshold").assertExists()
        composeTestRule.onNodeWithTag("page_edit_keep_button").performClick()
        composeTestRule.waitForIdle()

        // Stage B: Multi-Page Document Review
        composeTestRule.onNodeWithTag("scanner_document_review_screen").assertExists()
        composeTestRule.onNodeWithTag("review_page_card_1").assertExists()
        composeTestRule.onNodeWithTag("page_duplicate_1").performClick()
        composeTestRule.waitForIdle()
        assertEquals(2, vm.uiState.value.pages.size)

        // Delete confirmation dialog on page 2
        composeTestRule.onNodeWithTag("review_pages_grid").performScrollToIndex(1)
        composeTestRule.onNodeWithTag("page_delete_2").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("delete_page_confirm_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, vm.uiState.value.pages.size)

        // Stage C: Annotate
        composeTestRule.onNodeWithTag("review_pages_grid").performScrollToIndex(0)
        composeTestRule.onNodeWithTag("page_annotate_1").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_annotate_screen").assertExists()
        composeTestRule.onNodeWithTag("annotate_tool_eraser").performClick()
        composeTestRule.onNodeWithTag("annotate_tool_pen").performClick()
        composeTestRule.onNodeWithTag("annotate_color_blue").performClick()
        composeTestRule.onNodeWithTag("annotate_done_button").performClick()
        composeTestRule.waitForIdle()

        // Stage D: Export & Rename
        composeTestRule.onNodeWithTag("review_export_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("scanner_export_screen").assertExists()
        composeTestRule.onNodeWithTag("export_filename_input").performTextClearance()
        composeTestRule.onNodeWithTag("export_filename_input").performTextInput("Contract_Signed")
        composeTestRule.onNodeWithTag("export_format_png").performClick()
        composeTestRule.onNodeWithTag("export_format_pdf").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Contract_Signed.pdf").assertExists()
        composeTestRule.onNodeWithTag("export_save_device_button").assertExists()
        composeTestRule.onNodeWithTag("export_share_button").assertExists()

        // Back to Review -> Back triggers Discard Confirmation Dialog
        composeTestRule.onNodeWithTag("export_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("review_back_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("discard_confirm_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue("Expected discard confirmation to exit scanner", exited)
    }
}
