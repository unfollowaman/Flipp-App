package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.example.ui.theme.MyApplicationTheme
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.core.app.ApplicationProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import org.junit.Assert.assertTrue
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

/**
 * Generates raw 1215x2160 (w405dp-h720dp-xxhdpi, exact 9:16 = 1.778 <= 2.0) Compose renders
 * for conversion into opaque 24-bit RGB Play Store phone screenshots showing active workflows.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [34],
    qualifiers = "w405dp-h720dp-xxhdpi",
    shadows = [
        PlayStoreAssetsCaptureTest.ShadowPdfRendererImpl::class,
        PlayStoreAssetsCaptureTest.ShadowPdfRendererPageImpl::class
    ]
)
class PlayStoreAssetsCaptureTest {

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
            shadow.pageWidthPx = pageW
            shadow.pageHeightPx = pageH
            return pageShadow
        }

        @Implementation
        fun close() = Unit
    }

    @Implements(PdfRenderer.Page::class)
    class ShadowPdfRendererPageImpl {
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
            val w = destination.width.toFloat()
            val h = destination.height.toFloat()
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 30, 36) }
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(190, 195, 205) }
            val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(244, 212, 232) }
            canvas.drawRoundRect(w * 0.10f, h * 0.08f, w * 0.56f, h * 0.13f, 6f, 6f, headerPaint)
            canvas.drawRoundRect(w * 0.10f, h * 0.16f, w * 0.36f, h * 0.185f, 4f, 4f, accentPaint)
            val yOffsets = listOf(0.26f, 0.31f, 0.39f, 0.44f, 0.49f, 0.59f, 0.64f, 0.72f)
            val widthFracs = listOf(0.76f, 0.62f, 0.74f, 0.78f, 0.54f, 0.72f, 0.60f, 0.48f)
            yOffsets.zip(widthFracs).forEach { (yf, wf) ->
                canvas.drawRoundRect(w * 0.10f, h * yf, w * (0.10f + wf), h * (yf + 0.018f), 3f, 3f, linePaint)
            }
        }

        @Implementation
        fun close() = Unit
    }

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun createSamplePdf(name: String, lines: List<String>): Uri {
        PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
        val dir = File("build/tmp/play_store_sample_pdfs").apply { mkdirs() }
        val file = File(dir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                var y = 760f
                lines.forEachIndexed { idx, line ->
                    cs.beginText()
                    cs.setFont(if (idx == 0) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA, if (idx == 0) 18f else 12f)
                    cs.newLineAtOffset(48f, y)
                    cs.showText(line)
                    cs.endText()
                    y -= if (idx == 0) 32f else 20f
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun capturePlayRaw(fileName: String) {
        val outDir = File("build/outputs/play_store_raw").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        composeTestRule.waitForIdle()
        composeTestRule.onRoot().captureRoboImage(
            file = outFile,
            roborazziOptions = RoborazziOptions(
                taskType = RoborazziTaskType.Record,
                recordOptions = RoborazziOptions.RecordOptions(resizeScale = 1.0)
            )
        )
        assertTrue("Expected raw capture at ${outFile.absolutePath}", outFile.exists() && outFile.length() > 1024L)
    }

    @Test
    fun capturePlayStoreShellScreenshotsRaw() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                MainApp()
            }
        }
        capturePlayRaw("01_home.png")

        composeTestRule.onNodeWithTag("bottom_nav_tools").performClick()
        capturePlayRaw("02_tools.png")

        composeTestRule.onNodeWithTag("bottom_nav_settings").performClick()
        composeTestRule.onNodeWithTag("settings_open_source_licenses_button").performScrollTo()
        composeTestRule.onNodeWithTag("settings_privacy_policy_url_button").assertIsDisplayed()
        capturePlayRaw("05_settings_privacy.png")
    }

    @Test
    fun capturePlayStoreProtectPdfScreenshotRaw() {
        val pdfUri = createSamplePdf(
            name = "Contract_2026_Final.pdf",
            lines = listOf(
                "Vendor Service Agreement",
                "Effective Date: December 26, 2026",
                "All encryption runs locally with AES-256."
            )
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                ProtectPdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Contract_2026_Final.pdf").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("protect_password_input").performTextInput("FlippVault#2026")
        composeTestRule.onNodeWithTag("protect_confirm_password_input").performTextInput("FlippVault#2026")
        composeTestRule.onNodeWithTag("protect_strength_badge").assertIsDisplayed()
        capturePlayRaw("03_protect_pdf.png")
    }

    @Test
    fun capturePlayStoreEditPdfScreenshotRaw() {
        val pdfUri = createSamplePdf(
            name = "Clause_Review_Q4.pdf",
            lines = listOf(
                "Quarterly Agreement — Clause 4",
                "1. Scope: All PDF annotations stay offline on the user's device.",
                "2. Verification: Review highlighted clauses before export.",
                "3. Retention: Temporary scratch artifacts clear on exit."
            )
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                EditPdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }
        composeTestRule.waitUntil(5000) {
            composeTestRule.onAllNodesWithText("Clause_Review_Q4.pdf").fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithText("Rendering page 1...").fetchSemanticsNodes().isEmpty()
        }

        composeTestRule.onNodeWithTag("edit_tool_highlight").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_tool_highlight").assertIsSelected()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performScrollTo()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performTouchInput {
            swipe(
                start = Offset(width * 0.15f, height * 0.27f),
                end = Offset(width * 0.85f, height * 0.27f),
                durationMillis = 120
            )
        }

        composeTestRule.onNodeWithTag("edit_tool_shape").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_tool_shape").assertIsSelected()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performScrollTo()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performTouchInput {
            swipe(
                start = Offset(width * 0.15f, height * 0.37f),
                end = Offset(width * 0.85f, height * 0.54f),
                durationMillis = 120
            )
        }

        composeTestRule.onNodeWithTag("edit_tool_draw").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_tool_draw").assertIsSelected()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performScrollTo()
        composeTestRule.onNodeWithTag("edit_pdf_canvas_container").performTouchInput {
            down(Offset(width * 0.18f, height * 0.67f))
            moveTo(Offset(width * 0.30f, height * 0.61f))
            moveTo(Offset(width * 0.42f, height * 0.69f))
            moveTo(Offset(width * 0.56f, height * 0.60f))
            moveTo(Offset(width * 0.72f, height * 0.66f))
            up()
        }

        composeTestRule.onNodeWithTag("edit_tool_text").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("edit_tool_text").assertIsSelected()
        composeTestRule.onNodeWithTag("edit_pdf_text_note_input").performScrollTo().performTextInput("Approved — Clause 4")
        composeTestRule.waitUntil(3000) {
            composeTestRule.onAllNodesWithText("4 EDITS").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("edit_pdf_header_card").performScrollTo()
        composeTestRule.onNodeWithTag("draggable_text_note").performTouchInput {
            down(center)
            moveBy(Offset(270f, 40f))
            up()
        }
        capturePlayRaw("04_edit_pdf.png")
    }
}
