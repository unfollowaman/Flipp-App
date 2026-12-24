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
import com.example.ui.theme.MyApplicationTheme
import com.itextpdf.text.Document
import com.itextpdf.text.Image as ItextImage
import com.itextpdf.text.PageSize
import com.itextpdf.text.Paragraph
import com.itextpdf.text.exceptions.BadPasswordException
import com.itextpdf.text.pdf.PdfReader
import com.itextpdf.text.pdf.PdfWriter
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
            val reader = PdfReader(FileInputStream(input.fileDescriptor))
            try {
                if (reader.isEncrypted) throw SecurityException("Encrypted PDF")
                pages = reader.numberOfPages.coerceAtLeast(1)
            } finally {
                reader.close()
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
        workDir = Files.createTempDirectory("flipp_comp_opt_test_").toFile()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(context.cacheDir, "flipp_scratch_v1").deleteRecursively()
    }

    private fun createDetailedBitmap(width: Int, height: Int, seedOffset: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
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
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            for (p in 1..pageCount) {
                if (p > 1) doc.newPage()
                doc.add(Paragraph("Flipp Benchmark Document - Page $p"))
                val bmp = createDetailedBitmap(imageWidth, imageHeight, seedOffset = p)
                val imgBytes = ByteArrayOutputStream().use { baos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                    bmp.recycle()
                    baos.toByteArray()
                }
                val img = ItextImage.getInstance(imgBytes)
                img.scaleToFit(500f, 650f)
                doc.add(img)
            }
            doc.close()
        }
        return target
    }

    private fun buildRawBitmapPdf(target: File, pageCount: Int): File {
        val w = 2400
        val h = 1800
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            for (p in 1..pageCount) {
                if (p > 1) doc.newPage()
                doc.add(Paragraph("Scanned Raw Bitmap Page $p"))
                val rawRgb = ByteArray(w * h * 3)
                var o = 0
                for (y in 0 until h) {
                    val rowSeed = y * 3 + p * 29
                    for (x in 0 until w) {
                        val grain = ((x * 17 xor (y * 31 + p)) and 0x1F)
                        rawRgb[o++] = ((x + rowSeed + grain) and 0xFF).toByte()
                        rawRgb[o++] = (((y * 2) + x / 3 + grain) and 0xFF).toByte()
                        rawRgb[o++] = (((x xor y) + p * 19 + grain) and 0xFF).toByte()
                    }
                }
                val img = ItextImage.getInstance(w, h, 3, 8, rawRgb)
                img.scaleToFit(500f, 650f)
                doc.add(img)
            }
            doc.close()
        }
        return target
    }

    private fun buildCompactTextPdf(target: File, pageCount: Int): File {
        FileOutputStream(target).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            for (p in 1..pageCount) {
                if (p > 1) doc.newPage()
                doc.add(Paragraph("Clean text-only PDF page $p"))
            }
            doc.close()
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

        // Verify structural validity with both iTextG and PdfBox-Android
        PDFBoxResourceLoader.init(context)
        listOf(recommendedFile, maximumFile, losslessFile).forEach { out ->
            val reader = PdfReader(out.absolutePath)
            try {
                assertEquals(8, reader.numberOfPages)
                assertFalse(reader.isEncrypted)
            } finally {
                reader.close()
            }

            PDDocument.load(out).use { pd ->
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

        val reader = PdfReader(outFile.absolutePath)
        try {
            assertEquals(4, reader.numberOfPages)
        } finally {
            reader.close()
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
    fun compressPdf_encryptedPdf_rejectsWithBadPasswordAndKeepsUnethicalReadingFalse() {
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
            fail("Expected BadPasswordException on encrypted PDF")
        } catch (_: BadPasswordException) {
            // Expected
        }
        assertFalse(PdfReader.unethicalreading)
    }

    @Test
    fun compressPdf_preservesSmallAndTransparentMaskedImages() {
        val smallBmp = createDetailedBitmap(80, 80, seedOffset = 9)
        val smallBytes = ByteArrayOutputStream().use {
            smallBmp.compress(Bitmap.CompressFormat.PNG, 100, it)
            smallBmp.recycle()
            it.toByteArray()
        }

        val inputFile = File(workDir, "masked_icon.pdf")
        FileOutputStream(inputFile).use { out ->
            val doc = Document(PageSize.A4)
            PdfWriter.getInstance(doc, out)
            doc.open()
            doc.add(Paragraph("Small icon check"))
            val img = ItextImage.getInstance(smallBytes)
            doc.add(img)
            doc.close()
        }

        val outFile = File(workDir, "masked_icon_out.pdf")
        val metrics = FileOutputStream(outFile).use { fos ->
            PdfUtils.compressPdfWithMetrics(context, Uri.fromFile(inputFile), "MAXIMUM", fos)
        }
        assertEquals(0, metrics.imagesOptimized)
        val reader = PdfReader(outFile.absolutePath)
        try {
            assertEquals(1, reader.numberOfPages)
        } finally {
            reader.close()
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

        // Wait until background page-count lookup finishes updating the badge from 1 -> 10 pages
        composeTestRule.waitUntil(timeoutMillis = 10_000L) {
            runCatching {
                composeTestRule.onNodeWithText("All 10 pages").assertExists()
                true
            }.getOrDefault(false)
        }
        composeTestRule.onNodeWithText("All 10 pages").assertExists()

        // Scroll horizontal gallery all the way to page 10 (proves the 4-page cap is gone!)
        composeTestRule.onNodeWithTag("compress_pages_preview_list").performScrollToIndex(9)
        composeTestRule.onNodeWithTag("compress_page_preview_10").assertExists()

        // Verify Balanced preset is selected by default, then switch to Maximum
        composeTestRule.onNodeWithTag("compress_preset_RECOMMENDED").assertIsSelected()
        composeTestRule.onNodeWithTag("compress_preset_MAXIMUM").performClick()
        composeTestRule.onNodeWithTag("compress_preset_MAXIMUM").assertIsSelected()

        // Trigger real compression and verify Stage 4 completion UI & non-truncated "New File" button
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
