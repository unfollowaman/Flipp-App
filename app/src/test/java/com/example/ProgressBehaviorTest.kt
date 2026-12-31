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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.StitchInlineProgressCard
import com.example.ui.components.ToolProgressController
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w390dp-h844dp-xxhdpi",
    shadows = [
        ProgressBehaviorTest.ShadowPdfRendererImpl::class,
        ProgressBehaviorTest.ShadowPdfRendererPageImpl::class
    ]
)
class ProgressBehaviorTest {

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

    private lateinit var context: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        workDir = Files.createTempDirectory("flipp_progress_test_").toFile()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(context.cacheDir, "flipp_scratch_v1").deleteRecursively()
    }

    private fun createTextPdf(name: String, pages: Int): File {
        PDFBoxResourceLoader.init(context)
        val file = File(workDir, name)
        PDDocument().use { doc ->
            for (i in 1..pages) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 750f)
                    cs.showText("Flipp Offline Progress Test Page $i of $pages. Ensuring smooth honest feedback.")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun toolProgressController_neverDecreasesOrFakesCompletion_andFinishesAtOneHundred() = runBlocking {
        val controller = ToolProgressController()
        controller.begin(initialFraction = 0.05f, label = "Converting...", detail = "Opening PDF...")
        assertEquals(0.05f, controller.progress, 0.0001f)

        controller.advance(0.42f, detail = "Page 4 of 10")
        assertEquals(0.42f, controller.progress, 0.0001f)

        // Out-of-order smaller or negative updates must never reduce progress
        controller.advance(0.15f, detail = "Out of order callback")
        assertEquals(0.42f, controller.progress, 0.0001f)
        controller.advance(-0.20f)
        assertEquals(0.42f, controller.progress, 0.0001f)

        // Active advance clamps at 0.99f so 100% is reserved exclusively for genuine completion
        controller.advance(1.25f)
        assertEquals(0.99f, controller.progress, 0.0001f)

        controller.finishCleanly(finalLabel = "Word Document Ready!", settleDelayMs = 0L)
        assertEquals(1.0f, controller.progress, 0.0001f)
        assertEquals("Word Document Ready!", controller.statusLabel)

        // Verify range mapping is monotonic across page counts even when total is larger than 10
        val rangeController = ToolProgressController()
        rangeController.begin(initialFraction = 0.08f, label = "Rendering...")
        var previous = rangeController.progress
        for (page in 1..26) {
            rangeController.advanceRange(
                completed = page,
                total = 26,
                startFraction = 0.08f,
                endFraction = 0.96f,
                detail = "Page $page of 26"
            )
            assertTrue(
                "Range progress dipped at page $page: ${rangeController.progress} < $previous",
                rangeController.progress >= previous
            )
            previous = rangeController.progress
        }
        assertEquals(0.96f, rangeController.progress, 0.0001f)
    }

    @Test
    fun stitchInlineProgressCard_enforcesMonotonicBar_showsCheckmarkAt100_andResetsCleanly() {
        val progressState = mutableFloatStateOf(0.35f)
        composeTestRule.setContent {
            MyApplicationTheme {
                StitchInlineProgressCard(
                    label = "Converting PDF...",
                    progress = progressState.floatValue,
                    detail = "Running locally"
                )
            }
        }

        fun currentSemanticProgress(): Float {
            composeTestRule.waitForIdle()
            val node = composeTestRule.onNodeWithTag("tool_progress_card").fetchSemanticsNode()
            val info = node.config.getOrNull(SemanticsProperties.ProgressBarRangeInfo)
            return info?.current ?: -1f
        }

        assertEquals(0.35f, currentSemanticProgress(), 0.001f)

        // Attempting backward drop 0.35 -> 0.10 must be held at 0.35
        progressState.floatValue = 0.10f
        assertEquals(0.35f, currentSemanticProgress(), 0.001f)

        progressState.floatValue = 0.72f
        assertEquals(0.72f, currentSemanticProgress(), 0.001f)

        // Another backward drop 0.72 -> 0.40 must stay >= 0.72
        progressState.floatValue = 0.40f
        assertEquals(0.72f, currentSemanticProgress(), 0.001f)

        // Completion beat: reaches 1.0f, displays 100% + checkmark icon
        progressState.floatValue = 1.0f
        composeTestRule.mainClock.advanceTimeBy(500L)
        assertEquals(1.0f, currentSemanticProgress(), 0.001f)
        composeTestRule.onNodeWithText("100%").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_progress_complete_icon").assertIsDisplayed()

        // Starting a fresh task cycle after 100% cleanly resets downward to 0.04f
        progressState.floatValue = 0.04f
        assertEquals(0.04f, currentSemanticProgress(), 0.001f)
    }

    @Test
    fun pdfToWord_honestPerPageAndStageProgress_emitsMonotonicSeriesAndCompletesScreen() {
        val pdfFile = createTextPdf("ten_page_report.pdf", pages = 10)
        val progressEvents = mutableListOf<Pair<Float, String>>()
        val outBytes = ByteArrayOutputStream()

        PdfUtils.convertPdfToWordDocx(
            context = context,
            pdfUri = Uri.fromFile(pdfFile),
            outputStream = outBytes,
            onProgress = { fraction, status ->
                progressEvents += fraction to status
            }
        )

        assertTrue("Expected multi-step progress emissions, got ${progressEvents.size}", progressEvents.size >= 5)
        var prev = 0f
        for ((fraction, _) in progressEvents) {
            assertTrue("Expected active fraction in (0, 0.99], got $fraction", fraction > 0f && fraction <= 0.99f)
            assertTrue("Expected monotonic increase: $fraction < $prev", fraction >= prev)
            prev = fraction
        }
        assertTrue(
            "Expected per-page extraction and DOCX packaging stages, got: ${progressEvents.map { it.second }}",
            progressEvents.any { it.second.contains("page", ignoreCase = true) } &&
                progressEvents.any { it.second.contains("Word", ignoreCase = true) || it.second.contains("Packaging", ignoreCase = true) }
        )

        // Verify valid DOCX archive produced
        var hasDocumentXml = false
        ZipInputStream(outBytes.toByteArray().inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") hasDocumentXml = true
                entry = zis.nextEntry
            }
        }
        assertTrue("Generated DOCX archive missing word/document.xml", hasDocumentXml)

        // Verify UI flow on PdfToWordScreen completes cleanly through Stage 4
        composeTestRule.setContent {
            MyApplicationTheme {
                PdfToWordScreen(
                    onBack = {},
                    initialUri = Uri.fromFile(pdfFile)
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("pdf_to_word_action_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 15_000L) {
            composeTestRule.onAllNodesWithTag("tool_completion_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithText("Word Document Ready!").assertIsDisplayed()
    }

    @Test
    fun pdfToWord_corruptPdf_stopsProgressionAndShowsExplicitErrorWithRetry() {
        val corruptFile = File(workDir, "corrupted_input.pdf").apply {
            writeText("NOT_A_VALID_PDF_STREAM")
        }

        composeTestRule.setContent {
            MyApplicationTheme {
                PdfToWordScreen(
                    onBack = {},
                    initialUri = Uri.fromFile(corruptFile)
                )
            }
        }
        composeTestRule.waitForIdle()
        if (composeTestRule.onAllNodesWithTag("pdf_to_word_action_button").fetchSemanticsNodes().isNotEmpty()) {
            composeTestRule.onNodeWithTag("pdf_to_word_action_button").performClick()
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            composeTestRule.onAllNodesWithTag("tool_error_card").fetchSemanticsNodes().isNotEmpty()
        }

        composeTestRule.onNodeWithTag("tool_error_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("tool_error_retry_button").assertIsDisplayed()
        assertTrue(
            "Completion card must never appear on failed conversion",
            composeTestRule.onAllNodesWithTag("tool_completion_card").fetchSemanticsNodes().isEmpty()
        )

        // Retry returns user out of Stage 5 error card cleanly
        composeTestRule.onNodeWithTag("tool_error_retry_button").performClick()
        composeTestRule.waitForIdle()
        assertTrue(
            composeTestRule.onAllNodesWithTag("tool_error_card").fetchSemanticsNodes().isEmpty()
        )
    }
}
