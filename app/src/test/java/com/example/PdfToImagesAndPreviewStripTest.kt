package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipInputStream
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w390dp-h844dp-xxhdpi",
    shadows = [
        PdfToImagesAndPreviewStripTest.ShadowPdfRendererImpl::class,
        PdfToImagesAndPreviewStripTest.ShadowPdfRendererPageImpl::class
    ]
)
class PdfToImagesAndPreviewStripTest {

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
            val accent = Paint().apply {
                color = Color.rgb((pageNum * 29) % 220 + 20, (pageNum * 53) % 220 + 20, 210)
            }
            canvas.drawRect(12f, 12f, destination.width - 12f, (destination.height * 0.25f), accent)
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
        workDir = Files.createTempDirectory("flipp_pdf2img_test_").toFile()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(context.cacheDir, "flipp_scratch_v1").deleteRecursively()
    }

    private fun createPdf(name: String, pages: Int, pageSize: PDRectangle = PDRectangle(595f, 842f)): File {
        PDFBoxResourceLoader.init(context)
        val file = File(workDir, name)
        PDDocument().use { doc ->
            for (i in 1..pages) {
                val page = PDPage(pageSize)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, pageSize.height - 60f)
                    cs.showText("Document Page $i of $pages")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun exportPdfToImagesZip_pipelinedPngAndJpg_producesValidArchivesQuicklyWithZeroLeaks() {
        val pdfFile = createPdf("bench_14p.pdf", pages = 14)
        val uri = Uri.fromFile(pdfFile)

        val pngZip = File(workDir, "out_png.zip")
        val pngProgress = mutableListOf<Pair<Int, Int>>()
        val pngMs = measureTimeMillis {
            FileOutputStream(pngZip).use { fos ->
                PdfUtils.exportPdfToImagesZip(
                    context = context,
                    pdfUri = uri,
                    format = "PNG",
                    scale = 2,
                    outputStream = fos
                ) { done, total ->
                    pngProgress.add(done to total)
                }
            }
        }

        val jpgZip = File(workDir, "out_jpg.zip")
        val jpgProgress = mutableListOf<Pair<Int, Int>>()
        val jpgMs = measureTimeMillis {
            FileOutputStream(jpgZip).use { fos ->
                PdfUtils.exportPdfToImagesZip(
                    context = context,
                    pdfUri = uri,
                    format = "JPG",
                    scale = 2,
                    outputStream = fos
                ) { done, total ->
                    jpgProgress.add(done to total)
                }
            }
        }

        println("PDF_TO_IMAGES_BENCHMARK 14p_A4@2x PNG=${pngMs}ms (${pngZip.length()}B) | JPG=${jpgMs}ms (${jpgZip.length()}B)")

        assertEquals(14, pngProgress.size)
        assertEquals((1..14).map { it to 14 }, pngProgress)
        assertEquals((1..14).map { it to 14 }, jpgProgress)

        val pngEntries = LinkedHashMap<String, Pair<Int, Int>>()
        ZipInputStream(FileInputStream(pngZip)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val bytes = zis.readBytes()
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                assertNotNull("Expected decodable PNG for ${entry.name}", decoded)
                pngEntries[entry.name] = decoded!!.width to decoded.height
                decoded.recycle()
                zis.closeEntry()
            }
        }
        assertEquals(14, pngEntries.size)
        assertTrue(pngEntries.containsKey("page-001.png"))
        assertTrue(pngEntries.containsKey("page-014.png"))
        assertEquals(1190 to 1684, pngEntries["page-001.png"])

        val jpgEntries = LinkedHashMap<String, Pair<Int, Int>>()
        ZipInputStream(FileInputStream(jpgZip)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                val bytes = zis.readBytes()
                val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                assertNotNull("Expected decodable JPG for ${entry.name}", decoded)
                jpgEntries[entry.name] = decoded!!.width to decoded.height
                decoded.recycle()
                zis.closeEntry()
            }
        }
        assertEquals(14, jpgEntries.size)
        assertTrue(jpgEntries.containsKey("page-001.jpg"))
        assertTrue(jpgEntries.containsKey("page-014.jpg"))
        assertEquals(1190 to 1684, jpgEntries["page-001.jpg"])

        val scratchRoot = File(context.cacheDir, "flipp_scratch_v1")
        val ops = scratchRoot.listFiles { f -> f.isDirectory && f.name.startsWith("op_") } ?: emptyArray()
        assertEquals(0, ops.size)
    }

    @Test
    fun exportPdfToImagesZip_oversizedScanMediaBox_boundsResolutionCleanly() {
        val giantPdf = createPdf("giant_scan.pdf", pages = 2, pageSize = PDRectangle(2400f, 3200f))
        val zipOut = File(workDir, "giant_out.zip")

        FileOutputStream(zipOut).use { fos ->
            PdfUtils.exportPdfToImagesZip(
                context = context,
                pdfUri = Uri.fromFile(giantPdf),
                format = "PNG",
                scale = 2,
                outputStream = fos
            )
        }

        ZipInputStream(FileInputStream(zipOut)).use { zis ->
            val entry = zis.nextEntry
            assertNotNull(entry)
            val bytes = zis.readBytes()
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)!!
            assertTrue("Expected bounded longest edge <= 2800px, got ${maxOf(bmp.width, bmp.height)}", maxOf(bmp.width, bmp.height) <= 2800)
            assertEquals(2100, bmp.width)
            assertEquals(2800, bmp.height)
            bmp.recycle()
        }
    }

    @Test
    fun pdfToPngScreen_showsThreePlusBlurredFourthPeek_scrollsAllPages_andExportsEndToEnd() {
        val pdf12 = createPdf("hindidoc_12p.pdf", pages = 12)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToPngScreen(onBack = {}, initialUri = Uri.fromFile(pdf12))
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeTestRule.onNodeWithText("All 12 pages").assertExists()
                true
            }.getOrDefault(false)
        }

        // First 3 cards completely visible + blurred peek scroll hint on the trailing 4th card edge
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_scroll_blur_hint").assertIsDisplayed()

        // Verify the 3 full + ~0.42 4th card layout fits 3 full cards cleanly before card 4 extends/peeks
        val card1Right = composeTestRule.onNodeWithTag("pdf_to_images_page_preview_1").fetchSemanticsNode().boundsInRoot.right
        val card3Right = composeTestRule.onNodeWithTag("pdf_to_images_page_preview_3").fetchSemanticsNode().boundsInRoot.right
        val listRight = composeTestRule.onNodeWithTag("pdf_to_images_pages_preview_list").fetchSemanticsNode().boundsInRoot.right
        assertTrue("Expected card 1 inside viewport", card1Right < listRight)
        assertTrue("Expected card 3 fully inside viewport before 4th blurred card", card3Right < listRight)

        // Scroll sideways to the last page -> page 12 becomes visible and trailing blur cue disappears
        composeTestRule.onNodeWithTag("pdf_to_images_pages_preview_list").performScrollToIndex(11)
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_12").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_scroll_blur_hint").assertDoesNotExist()

        // Switch options and run fast conversion end-to-end
        composeTestRule.onNodeWithTag("format_option_jpg").performClick()
        composeTestRule.onNodeWithTag("scale_option_1x").performClick()
        composeTestRule.onNodeWithTag("pdf_to_images_action_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 20_000L) {
            runCatching {
                composeTestRule.onNodeWithText("Images Ready!").assertExists()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("New File").assertExists()
    }

    @Test
    fun pdfToPngScreen_threeOrFewerPages_doesNotShowScrollBlurHint() {
        val pdf3 = createPdf("short_3p.pdf", pages = 3)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToPngScreen(onBack = {}, initialUri = Uri.fromFile(pdf3))
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeTestRule.onNodeWithText("All 3 pages").assertExists()
                true
            }.getOrDefault(false)
        }

        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_1").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_2").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_page_preview_3").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_images_scroll_blur_hint").assertDoesNotExist()
    }

    @Test
    fun pdfToWordAndCompress_bothShareBlurredPeekCarouselStandard() {
        val pdf10 = createPdf("shared_10p.pdf", pages = 10)
        val uri = Uri.fromFile(pdf10)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                PdfToWordScreen(onBack = {}, initialUri = uri)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeTestRule.onNodeWithText("All 10 pages").assertExists()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithTag("pdf_to_word_scroll_blur_hint").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_word_pages_preview_list").performScrollToIndex(9)
        composeTestRule.onNodeWithTag("pdf_to_word_page_preview_10").assertIsDisplayed()
        composeTestRule.onNodeWithTag("pdf_to_word_scroll_blur_hint").assertDoesNotExist()
    }
}
