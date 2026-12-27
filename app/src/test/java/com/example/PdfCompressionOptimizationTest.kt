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
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import com.example.pdfengine.PdfPasswordException
import com.example.ui.theme.MyApplicationTheme
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
import kotlin.system.measureTimeMillis

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(
    sdk = [36],
    qualifiers = "w390dp-h844dp-xxhdpi",
    shadows = [
        PdfCompressionOptimizationTest.ShadowNativePdfRenderer::class,
        PdfCompressionOptimizationTest.ShadowNativePdfRendererPage::class
    ]
)
class PdfCompressionOptimizationTest {

    @Implements(PdfRenderer::class)
    class ShadowNativePdfRenderer {
        private var pages: Int = 1

        @Implementation
        fun __constructor__(input: ParcelFileDescriptor) {
            PDFBoxResourceLoader.init(ApplicationProvider.getApplicationContext())
            try {
                PDDocument.load(FileInputStream(input.fileDescriptor)).use { doc ->
                    if (doc.isEncrypted) throw SecurityException("Encrypted PDF")
                    pages = doc.numberOfPages.coerceAtLeast(1)
                }
            } catch (_: InvalidPasswordException) {
                throw SecurityException("Encrypted PDF")
            }
        }

        @Implementation
        fun getPageCount(): Int = pages

        @Implementation
        fun openPage(index: Int): PdfRenderer.Page {
            if (index !in 0 until pages) throw IllegalArgumentException("Invalid page $index")
            return Shadow.newInstanceOf(PdfRenderer.Page::class.java)
        }

        @Implementation
        fun close() = Unit
    }

    @Implements(PdfRenderer.Page::class)
    class ShadowNativePdfRendererPage {
        @Implementation
        fun getWidth(): Int = 595

        @Implementation
        fun getHeight(): Int = 842

        @Implementation
        fun render(destination: Bitmap, destClip: Rect?, transform: Matrix?, renderMode: Int) {
            val canvas = Canvas(destination)
            canvas.drawColor(Color.WHITE)
            val paint = Paint().apply { color = Color.DKGRAY }
            canvas.drawRect(8f, 8f, destination.width - 8f, 24f, paint)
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
        PDFBoxResourceLoader.init(context)
        workDir = Files.createTempDirectory("flipp_comp_opt_test_").toFile()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(context.cacheDir, "flipp_scratch_v1").deleteRecursively()
    }

    private fun createDetailedBitmap(width: Int, height: Int, seedOffset: Int, config: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, config)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.rgb(240, 244, 248))
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 45) {
            paint.color = Color.rgb(
                ((i * 53 + seedOffset * 19) % 210) + 20,
                ((i * 97 + seedOffset * 37) % 210) + 20,
                ((i * 31 + seedOffset * 71) % 210) + 20
            )
            paint.strokeWidth = 6f + (i % 7)
            val cx = ((i * 173 + seedOffset * 41) % width).toFloat()
            val cy = ((i * 211 + seedOffset * 29) % height).toFloat()
            canvas.drawCircle(cx, cy, (45 + (i * 13) % 160).toFloat(), paint)
            canvas.drawLine(0f, cy, width.toFloat(), (cy + 120f) % height, paint)
        }
        return bmp
    }

    private fun buildMultiImagePdf(
        target: File,
        pageCount: Int,
        imageWidth: Int = 2200,
        imageHeight: Int = 1600,
        jpegQuality: Int = 96
    ): File {
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            for (p in 1..pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val bmp = createDetailedBitmap(imageWidth, imageHeight, seedOffset = p)
                val imgBytes = ByteArrayOutputStream().use { baos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                    bmp.recycle()
                    baos.toByteArray()
                }
                val pdImg = JPEGFactory.createFromByteArray(doc, imgBytes)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 780f)
                    cs.showText("Flipp Benchmark Document - Page $p")
                    cs.endText()
                    cs.drawImage(pdImg, 48f, 380f, 500f, 360f)
                }
            }
            doc.save(target)
        }
        return target
    }

    private fun buildRawBitmapPdf(target: File, pageCount: Int): File {
        val w = 2400
        val h = 1800
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val pixels = IntArray(w * h)
            for (p in 1..pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                var o = 0
                for (y in 0 until h) {
                    val rowSeed = y * 3 + p * 29
                    for (x in 0 until w) {
                        val grain = ((x * 17 xor (y * 31 + p)) and 0x1F)
                        val r = (x + rowSeed + grain) and 0xFF
                        val g = ((y * 2) + x / 3 + grain) and 0xFF
                        val b = ((x xor y) + p * 19 + grain) and 0xFF
                        pixels[o++] = Color.rgb(r, g, b)
                    }
                }
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
                bmp.setPixels(pixels, 0, w, 0, 0, w, h)
                val pdImg = try {
                    LosslessFactory.createFromImage(doc, bmp)
                } finally {
                    bmp.recycle()
                }
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 780f)
                    cs.showText("Scanned Raw Bitmap Page $p")
                    cs.endText()
                    cs.drawImage(pdImg, 48f, 380f, 500f, 375f)
                }
            }
            doc.save(target)
        }
        return target
    }

    private fun buildCompactTextPdf(target: File, pageCount: Int): File {
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            for (p in 1..pageCount) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(48f, 760f)
                    cs.showText("Clean text-only PDF page $p")
                    cs.endText()
                }
            }
            doc.save(target)
        }
        return target
    }

    @Test
    fun compressPdf_recommendedAndMaximum_substantiallyShrinkMultiImagePdfAndPreserveReadability() {
        val inputFile = buildMultiImagePdf(
            target = File(workDir, "heavy_photos_8p.pdf"),
            pageCount = 8,
            imageWidth = 2200,
            imageHeight = 1600,
            jpegQuality = 97
        )
        val inputSize = inputFile.length()
        assertTrue("Expected realistic multi-page fixture > 1.5 MB, got $inputSize", inputSize > 1_500_000L)

        val losslessFile = File(workDir, "out_lossless.pdf")
        val recommendedFile = File(workDir, "out_recommended.pdf")
        val maximumFile = File(workDir, "out_maximum.pdf")

        lateinit var losslessMetrics: PdfCompressionMetrics
        lateinit var recommendedMetrics: PdfCompressionMetrics
        lateinit var maximumMetrics: PdfCompressionMetrics

        val losslessMs = measureTimeMillis {
            FileOutputStream(losslessFile).use { fos ->
                losslessMetrics = PdfUtils.compressPdfWithMetrics(
                    context = context,
                    pdfUri = Uri.fromFile(inputFile),
                    level = "LOSSLESS",
                    outputStream = fos
                )
            }
        }
        val recMs = measureTimeMillis {
            FileOutputStream(recommendedFile).use { fos ->
                recommendedMetrics = PdfUtils.compressPdfWithMetrics(
                    context = context,
                    pdfUri = Uri.fromFile(inputFile),
                    level = "RECOMMENDED",
                    outputStream = fos
                )
            }
        }
        val maxMs = measureTimeMillis {
            FileOutputStream(maximumFile).use { fos ->
                maximumMetrics = PdfUtils.compressPdfWithMetrics(
                    context = context,
                    pdfUri = Uri.fromFile(inputFile),
                    level = "MAXIMUM",
                    outputStream = fos
                )
            }
        }

        println(
            "COMPRESSION_BENCHMARK input=${inputSize}B | " +
                "LOSSLESS=${losslessFile.length()}B (${losslessMs}ms) | " +
                "RECOMMENDED=${recommendedFile.length()}B (${recMs}ms, optImgs=${recommendedMetrics.imagesOptimized}) | " +
                "MAXIMUM=${maximumFile.length()}B (${maxMs}ms, optImgs=${maximumMetrics.imagesOptimized})"
        )

        assertEquals(inputSize, recommendedMetrics.originalBytes)
        assertEquals(8, recommendedMetrics.imagesOptimized)
        assertEquals(8, maximumMetrics.imagesOptimized)
        assertEquals(0, losslessMetrics.imagesOptimized)

        assertTrue(
            "RECOMMENDED should achieve >= 35% savings on 2200px JPEG photos (in=$inputSize, out=${recommendedFile.length()})",
            recommendedFile.length() < (inputSize * 0.65).toLong()
        )
        assertTrue(
            "MAXIMUM should compress strictly more than RECOMMENDED (max=${maximumFile.length()}, rec=${recommendedFile.length()})",
            maximumFile.length() < recommendedFile.length()
        )
        assertTrue(
            "Lossless must never inflate PDF (lossless=${losslessFile.length()}, in=$inputSize)",
            losslessFile.length() <= inputSize
        )

        listOf(recommendedFile, maximumFile, losslessFile).forEach { out ->
            PDDocument.load(out).use { pd ->
                assertFalse(pd.isEncrypted)
                assertEquals(8, pd.numberOfPages)
                val extracted = PDFTextStripper().getText(pd)
                assertTrue(extracted.contains("Page 1"))
                assertTrue(extracted.contains("Page 8"))
            }
        }

        val scratchRoot = File(context.cacheDir, "flipp_scratch_v1")
        val ops = scratchRoot.listFiles { f -> f.isDirectory && f.name.startsWith("op_") } ?: emptyArray()
        assertEquals(0, ops.size)
    }

    @Test
    fun compressPdf_flateRawRgbBitmaps_convertsToCompactJpegs() {
        val inputFile = buildRawBitmapPdf(File(workDir, "raw_flate_4p.pdf"), pageCount = 4)
        val inputSize = inputFile.length()
        val outFile = File(workDir, "raw_compressed.pdf")

        val metrics = FileOutputStream(outFile).use { fos ->
            PdfUtils.compressPdfWithMetrics(
                context = context,
                pdfUri = Uri.fromFile(inputFile),
                level = "RECOMMENDED",
                outputStream = fos
            )
        }

        assertEquals(4, metrics.imagesOptimized)
        assertTrue(
            "Raw 2400x1800 Flate bitmap PDF should shrink substantially (in=$inputSize, out=${outFile.length()})",
            outFile.length() < (inputSize * 0.60).toLong()
        )

        PDDocument.load(outFile).use { pd ->
            assertEquals(4, pd.numberOfPages)
        }
    }

    @Test
    fun compressPdf_compactTextOnlyPdf_neverInflatesOutput() {
        val inputFile = buildCompactTextPdf(File(workDir, "compact_text_6p.pdf"), pageCount = 6)
        val outFile = File(workDir, "compact_out.pdf")

        val metrics = FileOutputStream(outFile).use { fos ->
            PdfUtils.compressPdfWithMetrics(
                context = context,
                pdfUri = Uri.fromFile(inputFile),
                level = "RECOMMENDED",
                outputStream = fos
            )
        }

        assertEquals(0, metrics.imagesOptimized)
        assertTrue(
            "Compact PDF should never grow larger than input (${outFile.length()} vs ${inputFile.length()})",
            outFile.length() <= inputFile.length()
        )
    }

    @Test
    fun compressPdf_encryptedPdf_rejectsWithPdfPasswordException() {
        val source = buildCompactTextPdf(File(workDir, "plain_src.pdf"), pageCount = 2)
        val locked = File(workDir, "locked.pdf")
        PdfUtils.protectPdf(
            context = context,
            pdfUri = Uri.fromFile(source),
            password = "secret-password",
            outputStream = FileOutputStream(locked)
        )

        val outFile = File(workDir, "locked_out.pdf")
        try {
            FileOutputStream(outFile).use { fos ->
                PdfUtils.compressPdf(context, Uri.fromFile(locked), outputStream = fos)
            }
            fail("Expected PdfPasswordException on encrypted PDF")
        } catch (_: PdfPasswordException) {
            // Expected
        }
    }

    @Test
    fun compressPdf_preservesSmallAndTransparentMaskedImages() {
        val smallBmp = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.argb(128, 30, 80, 200))
        }

        val inputFile = File(workDir, "masked_icon.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val pdImg = LosslessFactory.createFromImage(doc, smallBmp)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 12f)
                cs.newLineAtOffset(48f, 760f)
                cs.showText("Small icon check")
                cs.endText()
                cs.drawImage(pdImg, 48f, 640f, 80f, 80f)
            }
            doc.save(inputFile)
        }
        smallBmp.recycle()

        val outFile = File(workDir, "masked_icon_out.pdf")
        val metrics = FileOutputStream(outFile).use { fos ->
            PdfUtils.compressPdfWithMetrics(context, Uri.fromFile(inputFile), "MAXIMUM", fos)
        }
        assertEquals(0, metrics.imagesOptimized)
        PDDocument.load(outFile).use { pd ->
            assertEquals(1, pd.numberOfPages)
        }
    }

    @Test
    fun compressPdfScreen_displaysAllPagesBeyondFour_switchesPresets_andCompletesEndToEnd() {
        val tenPagePdf = buildMultiImagePdf(
            target = File(workDir, "preview_and_ui_10p.pdf"),
            pageCount = 10,
            imageWidth = 1400,
            imageHeight = 1000,
            jpegQuality = 95
        )
        val pdfUri = Uri.fromFile(tenPagePdf)

        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompressPdfScreen(onBack = {}, initialUri = pdfUri)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeTestRule.onNodeWithText("All 10 pages").assertExists()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("All 10 pages").assertExists()

        composeTestRule.onNodeWithTag("compress_pages_preview_list").performScrollToIndex(9)
        composeTestRule.onNodeWithTag("compress_page_preview_10").assertExists()

        composeTestRule.onNodeWithTag("compress_preset_RECOMMENDED").assertIsSelected()
        composeTestRule.onNodeWithTag("compress_preset_MAXIMUM").performClick()
        composeTestRule.onNodeWithTag("compress_preset_MAXIMUM").assertIsSelected()

        composeTestRule.onNodeWithTag("compress_action_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 25_000L) {
            runCatching {
                composeTestRule.onNodeWithText("Optimization Complete!").assertExists()
                true
            }.getOrDefault(false)
        }

        composeTestRule.onNodeWithText("New File").assertExists()
        composeTestRule.onNodeWithText("Images Optimized").assertExists()
        composeTestRule.onNodeWithText("10").assertExists()
    }
}
