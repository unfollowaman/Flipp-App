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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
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
        SplitPdfRangeInputTest.ShadowPdfRendererImpl::class,
        SplitPdfRangeInputTest.ShadowPdfRendererPageImpl::class
    ]
)
class SplitPdfRangeInputTest {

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
        tempDir = Files.createTempDirectory("split_range_test_").toFile()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
        appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("split_") }
            .forEach { it.delete() }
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
                    cs.showText("SPLIT_PAGE_MARKER_$pageNum")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return Uri.fromFile(file)
    }

    @Test
    fun splitPdfScreen_rangePillsAreCompactAndReadable_andSplitSelectedRange() {
        val sourcePdf = createPdf("handbook.pdf", pages = 6)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                SplitPdfScreen(onBack = {}, initialUri = sourcePdf)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.onAllNodes(hasText("Select range (1 to 6)")).fetchSemanticsNodes().isNotEmpty()
        }

        // Verify compact visual pill geometry (~120dp x 40dp, smaller than default 56dp M3 OutlinedTextField)
        val fromPillNode = composeTestRule.onNodeWithTag("split_from_input_pill").fetchSemanticsNode()
        val toPillNode = composeTestRule.onNodeWithTag("split_to_input_pill").fetchSemanticsNode()
        val density = appContext.resources.displayMetrics.density
        val fromHeightDp = fromPillNode.boundsInRoot.height / density
        val toHeightDp = toPillNode.boundsInRoot.height / density
        val fromWidthDp = fromPillNode.boundsInRoot.width / density
        val toWidthDp = toPillNode.boundsInRoot.width / density

        assertTrue("Expected compact From pill height <= 42dp, got $fromHeightDp", fromHeightDp <= 42f)
        assertTrue("Expected compact To pill height <= 42dp, got $toHeightDp", toHeightDp <= 42f)
        assertTrue("Expected compact From pill width <= 124dp, got $fromWidthDp", fromWidthDp <= 124f)
        assertTrue("Expected compact To pill width <= 124dp, got $toWidthDp", toWidthDp <= 124f)

        // Verify accessibility labels & editable text behavior
        composeTestRule.onNodeWithContentDescription("From page").assertTextContains("1")
        composeTestRule.onNodeWithContentDescription("To page").assertTextContains("6")

        composeTestRule.onNodeWithTag("split_from_input").performTextReplacement("2")
        composeTestRule.onNodeWithTag("split_to_input").performTextReplacement("4")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("split_from_input").assertTextContains("2")
        composeTestRule.onNodeWithTag("split_to_input").assertTextContains("4")

        composeTestRule.onNodeWithTag("split_action_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 15_000) {
            composeTestRule.onAllNodes(hasText("Split Complete!")).fetchSemanticsNodes().isNotEmpty()
        }

        val splitFile = appContext.cacheDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("split_") && it.name.endsWith(".pdf") }
            .maxByOrNull { it.lastModified() }
        assertNotNull("Expected split output artifact in cacheDir", splitFile)

        PDDocument.load(splitFile!!).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val s = PDFTextStripper()
            s.startPage = 1; s.endPage = 1
            assertTrue(s.getText(doc).contains("SPLIT_PAGE_MARKER_2"))
            s.startPage = 3; s.endPage = 3
            assertTrue(s.getText(doc).contains("SPLIT_PAGE_MARKER_4"))
        }
    }
}
